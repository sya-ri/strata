package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.TextShadow
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.runtime.semantics.SemanticsEntry
import dev.s7a.strata.runtime.spi.RuntimeUiFrame
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLProgressElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.Text
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Owns DOM nodes for exactly the current frame, indexed by retained presentation identity or decorative command position.
 * Render validates the full command stream before mutating the root; close removes and releases owned children while retaining the caller-owned root.
 * All calls require the browser's owning agent. Caller text is assigned as textContent and is never parsed as markup.
 */
@OptIn(InternalStrataRuntimeApi::class)
@Suppress("TooManyFunctions") // DOM adoption, validation and paint share one owner and lifetime.
internal class WebDomRenderer(
    private val root: HTMLElement,
    private val theme: WebTheme = WebTheme.Native,
    private var resources: WebUiResources? = WebUiResources(),
) : AutoCloseable {
    private var nodes = emptyMap<String, HTMLElement>()
    private val owned = LinkedHashSet<HTMLElement>()
    private val editors = WebEditorDom()
    private var initialized = false
    private var stylesheet: HTMLElement? = null
    private val originalTheme = root.getAttribute("data-strata-theme-root")
    private val hadStyle = root.hasAttribute("style")
    private val originalLayout =
        listOf("position", "width", "height").associateWith { property ->
            root.style.getPropertyValue(property) to root.style.getPropertyPriority(property)
        }

    /**
     * Applies one detached frame in paint order, preserving matching native element identity across reordering.
     */
    fun render(frame: RuntimeUiFrame) {
        val entries = entries(frame)
        if (initialized.not()) {
            adoptInitialDom(entries)
            stylesheet = installWebTheme(root, theme)
            initialized = true
        }
        editors.beginFrame()
        val next = LinkedHashMap<String, HTMLElement>()
        root.style.position = "relative"
        root.style.width = "${frame.size.width}px"
        root.style.height = "${frame.size.height}px"
        root.syncAttribute("data-strata-theme-root", theme.token)
        val budget = ImageBudget(entries)
        var cursor = root.firstChild
        entries.forEach { entry ->
            val previous = nodes[entry.identity]
            val element =
                if (previous?.tagName?.lowercase() == entry.tag) {
                    previous
                } else {
                    root.ownerDocument?.createElement(entry.tag) as HTMLElement
                }
            element.syncAttribute("data-strata-node", entry.identity)
            owned.add(element)
            element.syncAttribute("data-strata-theme", theme.token)
            update(element, entry, frame.size, budget)
            WebSemanticsDom.update(element, entry.semantic, entry.proxy, checkNotNull(resources))
            applyInputPolicy(element, entry)
            element.style.zIndex = entry.order.toString()
            val activeEditor = entry.editor != null && (root.ownerDocument?.activeElement === element || element.hasAttribute("data-strata-composing"))
            if (element === cursor) {
                cursor = cursor.nextSibling
            } else if (activeEditor.not() || element.parentNode !== root) {
                root.insertBefore(element, cursor)
            }
            next[entry.identity] = element
        }
        nodes.forEach { (identity, element) ->
            if (next[identity] !== element) release(element)
        }
        nodes = next
        editors.endFrame()
        entries.firstOrNull(::focusedEntry)?.let { entry ->
            val target = checkNotNull(nodes[entry.identity])
            if (root.ownerDocument?.activeElement !== target && target.isConnected) target.focus()
        }
    }

    private fun applyInputPolicy(
        element: HTMLElement,
        entry: Entry,
    ) {
        val displayOnly = entry.presentation?.displayOnly == true || entry.editor?.displayOnly == true
        element.syncAttribute("inert", if (displayOnly) "" else null)
        element.style.setProperty("overflow", if (displayOnly || entry.presentation != null || element is HTMLButtonElement) "hidden" else "")
        if (displayOnly) {
            element.tabIndex = -1
            element.style.setProperty("pointer-events", "none")
        }
    }

    private fun focusedEntry(entry: Entry): Boolean = entry.presentation?.displayOnly != true && entry.editor?.displayOnly != true && (entry.semantic?.let { it.owner?.let { owner -> owner.focused && owner.focusable } == true && it.semantics.disabled.not() } ?: (entry.editor?.focused == true || entry.presentation?.focused == true))

    override fun close() {
        editors.close()
        owned.toList().forEach(::release)
        nodes = emptyMap()
        stylesheet?.let { it.parentNode?.removeChild(it) }
        stylesheet = null
        resources = null
        if (initialized) {
            originalLayout.forEach { (property, value) -> root.style.setProperty(property, value.first, value.second) }
            // Reading the attribute first makes deferred inline style mutations visible to removal.
            if (hadStyle.not() && root.style.length == 0 && root.hasAttribute("style")) root.removeAttribute("style")
            if (originalTheme == null) root.removeAttribute("data-strata-theme-root") else root.setAttribute("data-strata-theme-root", originalTheme)
        }
    }

    private fun release(element: HTMLElement) {
        owned.remove(element)
        if (element is HTMLCanvasElement) {
            element.width = 0
            element.height = 0
        }
        element.parentNode?.removeChild(element)
    }

    /**
     * Identifies only rejected initial markup, before the renderer takes ownership of any supplied children.
     */
    internal class HydrationMismatch(
        message: String,
    ) : IllegalStateException(message)

    private inline fun checkMarkup(
        matches: Boolean,
        message: () -> String,
    ) {
        if (matches.not()) throw HydrationMismatch(message())
    }

    @Suppress("CyclomaticComplexMethod") // Validate every native kind before mutating generated markup.
    private fun adoptInitialDom(entries: List<Entry>) {
        checkMarkup(originalTheme == null || originalTheme == theme.token) { "Initial web root does not match the requested theme." }
        if (root.hasChildNodes().not()) return
        val initial = (0 until root.childNodes.length).map { index -> checkNotNull(root.childNodes.item(index)) }
        val elements = initial.filterIsInstance<HTMLElement>()
        checkMarkup(initial.all { it is HTMLElement || (it is Text && it.data.isBlank()) }) {
            "Initial web HTML contains unexpected text outside retained elements."
        }
        checkMarkup(elements.size == entries.size) { "Initial web HTML does not match the screen's element count." }
        val adopted = LinkedHashMap<String, HTMLElement>()
        entries.zip(elements).forEach { (entry, element) ->
            checkMarkup((element.getAttribute("data-strata-theme") ?: WebTheme.Native.token) == theme.token) {
                "Initial web HTML does not match the requested theme."
            }
            checkMarkup((0 until element.childNodes.length).all { element.childNodes.item(it) is Text }) {
                "Initial web HTML contains unexpected nested markup inside a retained element."
            }
            checkMarkup(element.getAttribute("data-strata-node") == entry.identity && element.tagName.lowercase() == entry.tag) {
                "Initial web HTML does not match the screen's retained identities and element kinds."
            }
            checkMarkup(entry.editor != null || element.textContent == entry.presentation?.displayLabel.orEmpty()) {
                "Initial web HTML does not match the screen's initial text; the screen factory must be deterministic."
            }
            checkInitialControl(element, entry)
            if (entry.editor != null) {
                checkMarkup(editors.matches(element, entry.editor)) { "Initial web editor settings or value do not match." }
            }
            adopted[entry.identity] = element
        }
        initial.filter { (it is HTMLElement).not() }.forEach { root.removeChild(it) }
        nodes = adopted
        owned.addAll(adopted.values)
    }

    private fun checkInitialControl(
        element: HTMLElement,
        entry: Entry,
    ) {
        if (element is HTMLButtonElement) {
            val value = entry.semantic?.semantics
            val slider = entry.presentation?.slider
            checkMarkup(element.getAttribute("aria-checked") == value?.checked?.toString()) {
                "Initial web HTML does not match the checked state."
            }
            if (entry.presentation?.kind == WebPresentation.Kind.Tab) {
                checkMarkup(element.getAttribute("aria-selected") == value?.selected?.toString()) {
                    "Initial web HTML does not match the tab selection."
                }
            }
            if (slider != null) {
                checkMarkup(
                    element.getAttribute("aria-valuenow") == webNumber(slider.value) &&
                        element.getAttribute("aria-valuemin") == webNumber(slider.minimum) &&
                        element.getAttribute("aria-valuemax") == webNumber(slider.maximum),
                ) { "Initial web HTML does not match the slider." }
            }
            val disabled = entry.semantic?.semantics?.disabled ?: (entry.presentation?.enabled != true)
            checkMarkup(element.disabled == disabled) {
                "Initial web HTML does not match the screen's initial enabled state."
            }
        }
        if (element is HTMLProgressElement) {
            val progress = entry.presentation?.progress
            val value = if (element.hasAttribute("value")) element.value else null
            checkMarkup(element.max == 1.0 && value == progress) {
                "Initial web HTML does not match the screen's initial progress."
            }
        }
    }

    private fun update(
        element: HTMLElement,
        entry: Entry,
        viewport: IntSize,
        imageBudget: ImageBudget,
    ) {
        val bounds = entry.bounds
        val style = element.style
        style.position = "absolute"
        style.boxSizing = "border-box"
        style.left = "${bounds.left}px"
        style.top = "${bounds.top}px"
        style.width = "${bounds.width}px"
        style.height = "${bounds.height}px"
        val presentation = entry.presentation
        style.font = presentation?.font ?: theme.font
        style.whiteSpace = "pre"
        style.setProperty("clip-path", clipPath(bounds, entry.clip))
        style.transform = ""
        entry.scaled?.let { scaled ->
            val destination = scaled.destination
            val sx = destination.width / scaled.source.width
            val sy = destination.height / scaled.source.height
            style.left = "${destination.left}px"
            style.top = "${destination.top}px"
            style.width = "${scaled.source.width}px"
            style.height = "${scaled.source.height}px"
            style.transformOrigin = "0 0"
            style.transform = "scale($sx,$sy)"
            style.setProperty("clip-path", scaledClipPath(scaled, entry.clip))
        }
        style.backgroundColor = entry.background
        style.lineHeight = presentation?.lineHeight?.let { "${it.toLong() + presentation.lineSpacing}px" }.orEmpty()
        val image = entry.image
        if (image != null) {
            imageBudget.paint(element as HTMLCanvasElement, image, viewport, entry.clip)
            return
        }
        if (entry.editor != null) {
            editors.update(element, entry.editor, checkNotNull(resources))
            return
        }
        textStyle(element, presentation)
        style.setProperty("pointer-events", if (element is HTMLButtonElement) "auto" else "none")
        if (element.textContent != presentation?.displayLabel.orEmpty()) element.textContent = presentation?.displayLabel.orEmpty()
        if (element is HTMLButtonElement) updateButton(element, entry)
        if (element is HTMLProgressElement) {
            element.max = 1.0
            val progress = presentation?.progress
            if (progress == null) element.removeAttribute("value") else element.value = progress
        }
    }

    private fun updateButton(
        element: HTMLButtonElement,
        entry: Entry,
    ) {
        val presentation = entry.presentation
        val style = element.style
        presentation?.slider?.let { slider ->
            element.syncAttribute("aria-valuemin", webNumber(slider.minimum))
            element.syncAttribute("aria-valuemax", webNumber(slider.maximum))
            element.syncAttribute("aria-valuenow", webNumber(slider.value))
            style.setProperty("--strata-position", "${webNumber(slider.fraction * 100.0)}%")
        }
        element.syncAttribute("type", "button")
        style.textDecoration = if (presentation?.underlined == true) "underline" else ""
        val disabled = entry.semantic?.semantics?.disabled ?: (presentation?.enabled != true)
        if (element.disabled != disabled) element.disabled = disabled
    }

    @Suppress("CyclomaticComplexMethod") // Exhaustive command decoding preserves paint order and nested clips.
    private fun entries(frame: RuntimeUiFrame): List<Entry> {
        val clips = ArrayDeque<FloatRect>()
        val entries = ArrayList<Entry>()
        frame.drawCommands.forEachIndexed { index, command ->
            val order = index.toLong() * 2 + 1
            when (command) {
                is DrawCommand.PushClip -> {
                    val bounds = floating(command.bounds)
                    clips.addLast(clips.lastOrNull()?.let { intersect(it, bounds) } ?: bounds)
                }

                is DrawCommand.PushFractionalClip -> {
                    clips.addLast(clips.lastOrNull()?.let { intersect(it, command.bounds) } ?: command.bounds)
                }

                DrawCommand.PopClip -> {
                    check(clips.removeLastOrNull() != null) { "Unmatched web clip end." }
                }

                is DrawCommand.FillRectangle -> {
                    val value = command.color.value
                    val color = cssColor(value)
                    entries.add(Entry("d$index", "span", command.bounds, clips.lastOrNull(), color, null, order = order))
                }

                is DrawCommand.Platform -> {
                    nativeEntry(command, clips.lastOrNull(), order)?.let(entries::add)
                }

                is DrawCommand.BlitImage -> {
                    entries.add(Entry("d$index", "canvas", command.destination, clips.lastOrNull(), "", null, image = command, order = order))
                }

                is DrawCommand.BlitImagePixels -> {
                    entries.add(Entry("d$index", "canvas", command.destination, clips.lastOrNull(), "", null, image = command, order = order))
                }

                is DrawCommand.SampledImage -> {
                    entries.add(Entry("d$index", "canvas", enclosing(command.destination, frame.size), clips.lastOrNull(), "", null, image = command, order = order))
                }
            }
        }
        check(clips.isEmpty()) { "Unterminated web clip." }
        val identities = HashSet<String>(entries.size)
        check(entries.all { identities.add(it.identity) }) { "Duplicate web presentation identity." }
        // Draw commands are already in paint order. Proxies appended below must never participate in native lookup.
        val drawn = entries.size
        val surfaces = WebSemanticsDom.entries(frame.semantics)
        surfaces.forEachIndexed { index, semantic ->
            val owner = checkNotNull(semantic.owner)
            val role = semantic.semantics.role
            // Empty siblings and ancestors share the next command's insertion point.
            // In tree order the native component emits its own semantics last at that point.
            val nextOrder = surfaces.getOrNull(index + 1)?.owner?.contentPaintOrder
            val native =
                if (role != null && owner.contentPaintOrder != nextOrder) {
                    entries.binarySearchBy(owner.contentPaintOrder.toLong() * 2 + 1, toIndex = drawn, selector = Entry::order)
                } else {
                    -1
                }
            if (0 <= native && nativeRole(entries[native]) == role) {
                entries[native] = entries[native].copy(semantic = semantic)
            } else {
                entries.add(Entry("s${owner.identity}", WebSemanticsDom.tag(semantic.semantics.role), semantic.bounds, floating(owner.visibleBounds), "", null, order = owner.paintOrder.toLong() * 2, semantic = semantic, proxy = true))
            }
        }
        return if (entries.size == drawn) entries else entries.sortedBy(Entry::order)
    }

    private fun nativeRole(entry: Entry): SemanticsRole? = entry.presentation?.kind?.role ?: entry.editor?.let { if (it.multiline) SemanticsRole.TextArea else SemanticsRole.TextField }

    /**
     * Converts straight ARGB channels without dropping alpha or browser-dependent named colors.
     */
    private fun cssColor(value: Int): String = "rgba(${value ushr 16 and 255},${value ushr 8 and 255},${value and 255},${(value ushr 24) / 255.0})"

    private fun intersect(
        left: FloatRect,
        right: FloatRect,
    ): FloatRect {
        val x = maxOf(left.left, right.left)
        val y = maxOf(left.top, right.top)
        return FloatRect(x, y, maxOf(x, minOf(left.right, right.right)), maxOf(y, minOf(left.bottom, right.bottom)))
    }

    private fun clipPath(
        bounds: IntRect,
        clip: FloatRect?,
    ): String {
        if (clip == null) return "none"
        val visible = intersect(floating(bounds), clip)
        return "inset(${visible.top - bounds.top}px ${maxOf(0f, bounds.right - visible.right)}px ${maxOf(0f, bounds.bottom - visible.bottom)}px ${visible.left - bounds.left}px)"
    }

    /**
     * Detached validated presentation operation; contains no event handler or mutable model reference.
     */
    private data class Entry(
        val identity: String,
        val tag: String,
        val bounds: IntRect,
        val clip: FloatRect?,
        val background: String,
        val presentation: WebPresentation?,
        val editor: WebEditorPresentation? = null,
        val image: DrawCommand? = null,
        val scaled: WebScaledPresentation? = null,
        val order: Long,
        val semantic: SemanticsEntry? = null,
        val proxy: Boolean = false,
    )

    private fun floating(bounds: IntRect): FloatRect = FloatRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())

    private fun enclosing(
        bounds: FloatRect,
        viewport: IntSize,
    ): IntRect =
        IntRect(
            floor(bounds.left).toInt().coerceIn(0, viewport.width),
            floor(bounds.top).toInt().coerceIn(0, viewport.height),
            ceil(bounds.right).toInt().coerceIn(0, viewport.width),
            ceil(bounds.bottom).toInt().coerceIn(0, viewport.height),
        )

    private fun nativeEntry(
        command: DrawCommand.Platform,
        clip: FloatRect?,
        order: Long,
    ): Entry? {
        val scaled = command.command as? WebScaledPresentation
        return when (val presentation = scaled?.presentation ?: command.command) {
            is WebPresentation -> Entry("n${presentation.identity}", presentation.kind.tag, command.bounds, clip, "", presentation, scaled = scaled, order = order)
            is WebEditorPresentation -> Entry("n${presentation.identity}", if (presentation.multiline) "textarea" else "input", command.bounds, clip, "", null, presentation, scaled = scaled, order = order)
            else -> null
        }
    }

    private fun scaledClipPath(
        scaled: WebScaledPresentation,
        clip: FloatRect?,
    ): String {
        if (clip == null) return "none"
        val bounds = scaled.destination
        val visible = intersect(bounds, clip)
        val sx = bounds.width / scaled.source.width
        val sy = bounds.height / scaled.source.height
        return "inset(${(visible.top - bounds.top) / sy}px ${maxOf(0f, bounds.right - visible.right) / sx}px ${maxOf(0f, bounds.bottom - visible.bottom) / sy}px ${(visible.left - bounds.left) / sx}px)"
    }

    /**
     * Divides the remaining frame budget between unpainted images and recycles unused shares after clipping.
     */
    private class ImageBudget(
        entries: List<Entry>,
    ) {
        private var pixels = WebImageRasterizer.FRAME_PIXELS
        private var images = entries.count { it.image != null }

        /**
         * Charges only the backing bitmap retained by the element.
         */
        fun paint(
            canvas: HTMLCanvasElement,
            image: DrawCommand,
            viewport: IntSize,
            clip: FloatRect?,
        ) {
            canvas.style.setProperty("pointer-events", "none")
            canvas.style.setProperty("clip-path", "none")
            WebImageRasterizer.draw(canvas, image, viewport, clip, pixels / images)
            pixels -= canvas.width * canvas.height
            images--
        }
    }

    private fun textStyle(
        element: HTMLElement,
        presentation: WebPresentation?,
    ) {
        val style = element.style
        if (presentation?.kind == WebPresentation.Kind.Text) {
            // CSS splits leading above and below each line. Remove the first half-gap without changing the retained text node.
            if (0 < presentation.lineSpacing) {
                element.syncAttribute("data-strata-spaced", "")
                style.setProperty("--strata-leading", "${webNumber(-presentation.lineSpacing / 2.0)}px")
            } else {
                element.removeAttribute("data-strata-spaced")
                style.removeProperty("--strata-leading")
            }
            val foreground = if (presentation.enabled) presentation.style.color else presentation.style.disabledColor ?: presentation.style.color
            style.color = cssColor(foreground.value)
            style.textShadow =
                when (val shadow = presentation.style.shadow) {
                    null -> "none"
                    TextShadow.Automatic -> "1px 1px ${cssColor((foreground.value and 0xff000000.toInt()) or ((foreground.value and 0xfcfcfc) ushr 2))}"
                    is TextShadow.Color -> "1px 1px ${cssColor(shadow.color.value)}"
                }
        } else {
            style.color = ""
            style.textShadow = ""
        }
    }
}

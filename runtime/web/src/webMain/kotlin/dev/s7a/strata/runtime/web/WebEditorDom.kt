package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.TextInputAppearance
import dev.s7a.strata.render.DrawImage
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import kotlin.js.JsReference
import kotlin.js.get
import kotlin.js.toJsReference

/**
 * Updates retained native editing elements without replacing selection or composition.
 * The owning renderer and browser agent cache one PNG per distinct immutable image identity in the current frame.
 * Completed frames release unused images; terminal renderer cleanup clears every key and encoded value.
 * During a render, retained entries are bounded by the previous and incoming frames together.
 */
internal class WebEditorDom : AutoCloseable {
    private val frames = NativeMap<JsReference<DrawImage>, JsReference<CachedFrame>>()

    /**
     * Starts current-image tracking after the renderer has validated the incoming frame.
     */
    fun beginFrame() {
        frames.forEach { frame, _ -> frame.get().used = false }
    }

    /**
     * Releases images absent from the completed frame, including removed or default-styled editors.
     */
    fun endFrame() {
        frames.forEach { frame, image ->
            if (frame.get().used.not()) frames.delete(image)
        }
    }

    override fun close() {
        frames.clear()
    }

    /**
     * Validate both the serialized document and any live edits made before the host acquired the DOM.
     */
    fun matches(
        element: HTMLElement,
        editor: WebEditorPresentation,
    ): Boolean {
        if (element.getAttribute("data-strata-editor") != editor.identity.toString()) return false
        return when (element) {
            is HTMLInputElement -> {
                element.type == fieldType && element.disabled == editor.enabled.not() &&
                    element.maxLength == editor.maxLength && element.defaultValue == editor.value &&
                    element.value == editor.value
            }

            is HTMLTextAreaElement -> {
                element.wrap == wrapMode(editor) && element.disabled == editor.enabled.not() &&
                    element.maxLength == editor.maxLength && element.defaultValue == editor.value &&
                    element.value == editor.value
            }

            else -> {
                false
            }
        }
    }

    private val fieldType = "text"

    private fun wrapMode(editor: WebEditorPresentation): String = if (editor.wrap) "soft" else "off"

    /**
     * Applies only changed canonical values; active composition remains owned by the native editor.
     */
    fun update(
        element: HTMLElement,
        editor: WebEditorPresentation,
        resources: WebUiResources,
    ) {
        val style = element.style
        style.lineHeight = "${(9L + editor.lineSpacing).coerceAtMost(Int.MAX_VALUE.toLong())}px"
        style.resize = "none"
        style.whiteSpace = if (editor.wrap) "pre-wrap" else "pre"
        style.overflowWrap = if (editor.wrap) "anywhere" else "normal"
        val foreground = if (editor.enabled) editor.style.color else editor.style.disabledColor ?: editor.style.color
        style.color = cssColor(foreground.value)
        style.setProperty("pointer-events", "auto")
        element.syncAttribute("data-strata-editor", editor.identity.toString())
        element.syncAttribute("maxlength", editor.maxLength.toString())
        element.syncAttribute("disabled", if (editor.enabled) null else "")
        if (editor.enabled.not() || editor.displayOnly) {
            element.removeAttribute("data-strata-composing")
            element.removeAttribute("data-strata-beforeinput")
        }
        val composing = element.hasAttribute("data-strata-composing")
        when (element) {
            is HTMLInputElement -> field(element, editor, composing)
            is HTMLTextAreaElement -> area(element, editor, composing)
        }
        appearance(element, editor, resources)
    }

    private fun field(
        element: HTMLInputElement,
        editor: WebEditorPresentation,
        composing: Boolean,
    ) {
        element.syncAttribute("type", fieldType)
        if (composing) return
        // On a pristine input, changing the value attribute also replaces the live text and selection.
        if (element.value != editor.value) {
            val start = element.selectionStart ?: 0
            val end = element.selectionEnd ?: start
            val direction = element.selectionDirection ?: "none"
            element.value = editor.value
            element.setSelectionRange(start, end, direction)
        }
        element.syncAttribute("value", editor.value)
    }

    private fun area(
        element: HTMLTextAreaElement,
        editor: WebEditorPresentation,
        composing: Boolean,
    ) {
        element.syncAttribute("wrap", wrapMode(editor))
        if (composing) return
        if (element.value != editor.value) {
            val start = element.selectionStart ?: 0
            val end = element.selectionEnd ?: start
            val direction = element.selectionDirection ?: "none"
            element.value = editor.value
            element.setSelectionRange(start, end, direction)
        }
        if (element.defaultValue != editor.value) element.defaultValue = editor.value
    }

    private fun appearance(
        element: HTMLElement,
        editor: WebEditorPresentation,
        resources: WebUiResources,
    ) {
        val style = element.style
        // The border shorthand resets the image on every update, even when its pixels and slices are unchanged.
        style.borderStyle = "solid"
        style.borderColor = "#777"
        style.setProperty("border-image-width", "1")
        style.setProperty("border-image-outset", "0")
        val appearance = editor.appearance
        if (appearance is TextInputAppearance.Custom) {
            style.setProperty("caret-color", cssColor(appearance.caretColor.value))
            val source =
                when {
                    editor.enabled.not() -> appearance.disabled
                    editor.focused -> appearance.focused
                    else -> appearance.normal
                }
            val image =
                when (source) {
                    is ImageSource.Pixels -> source.image
                    is ImageSource.Resource -> checkNotNull(resources.images[source.id])
                }
            val border = appearance.border
            style.padding = "${maxOf(0, 4 - border.top)}px ${maxOf(0, 4 - border.right)}px ${maxOf(0, 4 - border.bottom)}px ${maxOf(0, 4 - border.left)}px"
            style.backgroundColor = "transparent"
            style.borderWidth = "${border.top}px ${border.right}px ${border.bottom}px ${border.left}px"
            style.setProperty("border-image-source", "url(${dataUrl(image)})")
            style.setProperty("border-image-slice", "${border.top} ${border.right} ${border.bottom} ${border.left} fill")
            style.setProperty("border-image-repeat", "repeat")
        } else {
            style.padding = "3px"
            style.borderWidth = "1px"
            style.backgroundColor = ""
            style.removeProperty("caret-color")
            style.removeProperty("border-image-source")
            style.removeProperty("border-image-slice")
            style.removeProperty("border-image-repeat")
        }
    }

    private fun dataUrl(image: DrawImage): String {
        val key = image.toJsReference()
        val frame =
            frames.get(key)?.get() ?: CachedFrame(WebImageRasterizer.dataUrl(image)).also {
                frames.set(key, it.toJsReference())
            }
        frame.used = true
        return frame.url
    }

    private fun cssColor(value: Int): String = "rgba(${value ushr 16 and 255},${value ushr 8 and 255},${value and 255},${(value ushr 24) / 255.0})"

    /**
     * Derived immutable PNG with current-frame membership owned by this renderer.
     */
    private class CachedFrame(
        val url: String,
    ) {
        var used: Boolean = true
    }
}

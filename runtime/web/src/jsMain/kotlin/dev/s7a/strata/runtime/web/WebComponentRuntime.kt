@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.ImageScale
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.component.Observe
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.TabSelectionIndicator
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TextInputAppearance
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.spi.ComponentEvaluator
import dev.s7a.strata.spi.ComponentRuntime
import dev.s7a.strata.spi.ComponentRuntimeBridge
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.TooltipModifier
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextWrap
import dev.s7a.strata.text.UiText
import kotlinx.browser.document
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import kotlin.math.ceil

/**
 * Resolves native browser presentations during owner-agent component evaluation.
 * Each host owns its identity sequence; immutable frames retain no evaluator or application callbacks.
 */
@Suppress("TooManyFunctions")
internal class WebComponentRuntime(
    private val theme: WebTheme = WebTheme.Native,
    internal val resources: WebUiResources = WebUiResources(),
) : ComponentRuntime {
    override fun retainEvaluator(): ComponentEvaluator = ComponentEvaluator { content -> ComponentRuntimeBridge.evaluate(this, content) }

    override fun tooltip(
        modifier: Modifier,
        text: UiText,
        delayMillis: Long,
    ): Modifier = tooltip(modifier, text, true, delayMillis)

    override fun tooltip(
        modifier: Modifier,
        content: Element,
        decorated: Boolean,
        delayMillis: Long,
    ): Modifier {
        val tooltipContent =
            evaluateComponentTree {
                val surface = if (decorated) Modifier.then(WebTooltipSurface(theme)).padding(3) else Modifier
                Stack(modifier = surface) {
                    element(content)
                }
            }
        return modifier.then(TooltipModifier(tooltipContent, delayMillis))
    }

    override fun progressBar(
        progress: Double,
        size: IntSize,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element {
        require(0 < size.width && 0 < size.height) { "ProgressBar size must be positive." }
        return WebPrimitiveElement(
            WebPresentation(0, WebPresentation.Kind.Progress, "${(progress * 100.0).toInt()}%", true, TextStyle.Normal, progress),
            size,
            ::allocateIdentity,
            modifier,
            key,
        )
    }

    override fun loadingIndicator(
        size: IntSize,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element {
        require(0 < size.width && 0 < size.height) { "LoadingIndicator size must be positive." }
        return WebPrimitiveElement(
            WebPresentation(0, WebPresentation.Kind.Progress, "", true, TextStyle.Normal),
            size,
            ::allocateIdentity,
            modifier,
            key,
        )
    }

    override fun checkbox(
        label: UiText,
        state: CheckboxState,
        width: Int,
        enabled: Boolean,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        WebControlElement(
            WebControl.Checkbox(state, controlLabel(label, enabled, WebPresentation.Kind.Checkbox)),
            width,
            ::allocateIdentity,
            modifier,
            key,
        )

    override fun cycleButton(
        state: CycleButtonState<*>,
        labels: List<UiText>,
        width: Int,
        enabled: Boolean,
        modifier: Modifier,
        key: ElementKey<*>?,
        scrollEnabled: Boolean,
    ): Element {
        val options = labels.map { controlLabel(it, enabled, WebPresentation.Kind.CycleButton) }
        return WebControlElement(WebControl.Cycle(state, options, scrollEnabled), width, ::allocateIdentity, modifier, key)
    }

    override fun slider(
        label: UiText,
        state: SliderState,
        width: Int,
        enabled: Boolean,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        WebControlElement(
            WebControl.Slider(state, controlLabel(label, enabled, WebPresentation.Kind.Slider)),
            width,
            ::allocateIdentity,
            modifier,
            key,
        )

    private fun controlLabel(
        text: UiText,
        enabled: Boolean,
        kind: WebPresentation.Kind,
    ): WebPresentation = WebPresentation(0, kind, resources.resolveText(text), enabled, TextStyle.Normal, font = fontOf(text))

    override fun text(
        text: UiText,
        style: TextStyle,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element = primitive(resources.resolveText(text), WebPresentation.Kind.Text, style, true, null, modifier, key, fontOf(text))

    override fun text(
        text: UiText,
        layout: TextLayout,
        style: TextStyle,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        when (layout) {
            TextLayout.SingleLine -> text(text, style, modifier, key)
            is TextLayout.Multiline -> WebTextElement(resources.resolveText(text), fontOf(text), if (resources.defaultFont?.availableCss == null) 24 else 9, style, layout, this, modifier, key)
        }

    override fun button(
        label: UiText,
        width: Int,
        enabled: Boolean,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element = primitive(resources.resolveText(label), WebPresentation.Kind.Button, TextStyle.Normal, enabled, width, modifier, key)

    override fun textField(
        state: TextFieldState,
        size: IntSize,
        enabled: Boolean,
        style: TextStyle,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element = editor(WebEditorState.Field(state), size, enabled, style, TextInputAppearance.Default, editingFont, false, 0, modifier, key)

    override fun textField(
        state: TextFieldState,
        size: IntSize,
        appearance: TextInputAppearance,
        enabled: Boolean,
        style: TextStyle,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        editor(
            WebEditorState.Field(state),
            size,
            enabled,
            style,
            appearance,
            editingFont,
            false,
            0,
            modifier,
            key,
        )

    override fun textField(
        state: TextFieldState,
        size: IntSize,
        enabled: Boolean,
        style: TextStyle,
        font: ResourceId,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        editor(
            WebEditorState.Field(state),
            size,
            enabled,
            style,
            TextInputAppearance.Default,
            resolveFont(font),
            false,
            0,
            modifier,
            key,
        )

    override fun textField(
        state: TextFieldState,
        size: IntSize,
        appearance: TextInputAppearance,
        enabled: Boolean,
        style: TextStyle,
        font: ResourceId,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        editor(
            WebEditorState.Field(state),
            size,
            enabled,
            style,
            appearance,
            resolveFont(font),
            false,
            0,
            modifier,
            key,
        )

    override fun textArea(
        state: TextAreaState,
        viewport: TextAreaViewport,
        enabled: Boolean,
        style: TextStyle,
        wrap: TextWrap,
        lineSpacing: Int,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        editor(
            WebEditorState.Area(state),
            editorSize(viewport, lineSpacing),
            enabled,
            style,
            TextInputAppearance.Default,
            editingFont,
            wrap != TextWrap.None,
            lineSpacing,
            modifier,
            key,
        )

    override fun textArea(
        state: TextAreaState,
        viewport: TextAreaViewport,
        appearance: TextInputAppearance,
        enabled: Boolean,
        style: TextStyle,
        wrap: TextWrap,
        lineSpacing: Int,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        editor(
            WebEditorState.Area(state),
            editorSize(viewport, lineSpacing),
            enabled,
            style,
            appearance,
            editingFont,
            wrap != TextWrap.None,
            lineSpacing,
            modifier,
            key,
        )

    override fun textArea(
        state: TextAreaState,
        viewport: TextAreaViewport,
        enabled: Boolean,
        style: TextStyle,
        font: ResourceId,
        wrap: TextWrap,
        lineSpacing: Int,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        editor(
            WebEditorState.Area(state),
            editorSize(viewport, lineSpacing),
            enabled,
            style,
            TextInputAppearance.Default,
            resolveFont(font),
            wrap != TextWrap.None,
            lineSpacing,
            modifier,
            key,
        )

    override fun textArea(
        state: TextAreaState,
        viewport: TextAreaViewport,
        appearance: TextInputAppearance,
        enabled: Boolean,
        style: TextStyle,
        font: ResourceId,
        wrap: TextWrap,
        lineSpacing: Int,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element =
        editor(
            WebEditorState.Area(state),
            editorSize(viewport, lineSpacing),
            enabled,
            style,
            appearance,
            resolveFont(font),
            wrap != TextWrap.None,
            lineSpacing,
            modifier,
            key,
        )

    private fun editorSize(
        viewport: TextAreaViewport,
        spacing: Int,
    ): IntSize =
        when (viewport) {
            is TextAreaViewport.Size -> {
                viewport.size
            }

            is TextAreaViewport.Lines -> {
                val height = 17L + (viewport.lines - 1L) * (9L + spacing)
                IntSize(viewport.width, height.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
        }

    private fun resolveFont(font: ResourceId): String = resources.fonts[font]?.availableCss ?: resources.defaultFont?.availableCss ?: theme.font

    private fun editor(
        state: WebEditorState,
        size: IntSize,
        enabled: Boolean,
        style: TextStyle,
        appearance: TextInputAppearance,
        font: String,
        wrap: Boolean,
        spacing: Int,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element {
        val frame =
            if (appearance is TextInputAppearance.Custom && validFrames(appearance).not()) {
                TextInputAppearance.Default
            } else {
                appearance
            }
        return WebEditorElement(state, size, enabled, style, frame, font, wrap, spacing, this, modifier, key)
    }

    private fun validFrames(appearance: TextInputAppearance.Custom): Boolean {
        val sources = listOf(appearance.normal, appearance.focused, appearance.disabled)
        return sources.all { source ->
            val image = resolveImage(source)
            image.hasCenter(appearance.border) && WebImageRasterizer.canEncode(image.size)
        }
    }

    /**
     * Current retained editors, registered only while attached and removed before state release.
     */
    internal val editors: MutableMap<Int, WebEditorElement.Node> = LinkedHashMap()

    override fun tab(
        label: UiText,
        selected: Boolean,
        width: Int,
        enabled: Boolean,
        indicator: TabSelectionIndicator,
        customIndicator: Element?,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element {
        require(0 < width) { "Tab width must be positive." }
        val presentation =
            WebPresentation(
                0,
                WebPresentation.Kind.Tab,
                resources.resolveText(label),
                enabled,
                TextStyle.Normal,
                font = fontOf(label),
                selected = selected,
                underlined = selected && indicator is TabSelectionIndicator.Underline,
            )
        return WebPrimitiveElement(presentation, IntSize(width, 32), ::allocateIdentity, modifier, key, customIndicator)
    }

    override fun slot(
        binding: SlotBinding?,
        highlightable: Boolean,
        item: Element?,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element = WebSlotElement(highlightable && binding == null, item.takeIf { binding == null }, modifier, key)

    override fun scrollArea(
        state: ScrollState,
        content: Element,
        scrollRate: Int,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element = WebScrollElement(state, scrollRate, content, modifier, key)

    override fun scrollbar(
        state: ScrollState,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element = WebScrollbarElement(state, modifier, key)

    override fun image(
        source: ImageSource,
        sourceRegion: IntRect?,
        size: IntSize?,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element {
        val image = resolveImage(source)
        val region = sourceRegion ?: IntRect(0, 0, image.size.width, image.size.height)
        return WebImageElement(image, region, size ?: IntSize(region.width, region.height), WebImageElement.Layers.Image, modifier, key)
    }

    override fun playerHead(
        source: PlayerSkinSource,
        size: Int,
        showHat: Boolean,
        loading: Element?,
        failure: Element?,
        modifier: Modifier,
        key: ElementKey<*>?,
    ): Element {
        fun head(
            image: DrawImage,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val layers = if (showHat) WebImageElement.Layers.FaceWithHat else WebImageElement.Layers.Face
            return WebImageElement(image, IntRect(8, 8, 16, 16), IntSize(size, size), layers, modifier, key)
        }
        if (source is PlayerSkinSource.Pixels) return head(source.skin, modifier, key)
        val resolved = resources.skins?.invoke(source)
        return evaluateComponentTree {
            if (resolved == null) {
                Stack(modifier.size(size, size), key, Alignment.Center) {
                    if (failure != null) element(failure)
                }
            } else {
                Observe(resolved, modifier.size(size, size), key) { skin ->
                    val current =
                        when (skin) {
                            WebPlayerSkin.Loading -> loading
                            WebPlayerSkin.Failed -> failure
                            is WebPlayerSkin.Ready -> if (skin.image.size == IntSize(64, 64)) head(skin.image, Modifier, null) else failure
                        }
                    if (current == null) Spacer(Modifier.size(size, size)) else element(current)
                }
            }
        }
    }

    override fun imageBackground(
        modifier: Modifier,
        source: ImageSource,
        scale: ImageScale,
    ): Modifier {
        val image = resolveImage(source)
        return if (image.hasCenter(Insets.Zero)) modifier.then(WebImageBackground(image, scale)) else modifier
    }

    override fun imageBackground(
        modifier: Modifier,
        source: ImageSource,
        border: Insets,
        centerMode: NineSliceCenterMode,
    ): Modifier {
        val image = resolveImage(source)
        if (image.hasCenter(Insets.Zero).not()) return modifier
        return modifier.then(WebImageBackground(image, border = border.takeIf { image.hasCenter(it) }, centerMode = centerMode))
    }

    override fun menuBackground(
        modifier: Modifier,
    ): Modifier = modifier.background(ArgbColor(0xFF292522.toInt()))

    override fun containerBackground(
        modifier: Modifier,
        rows: Int,
    ): Modifier {
        require(rows in 1..6) { "Container row count must be between one and six." }
        return modifier.size(176, 114 + rows * 18).background(ArgbColor(0xFFC6C6C6.toInt()))
    }

    private val editingFont: String get() = resources.defaultFont?.availableCss ?: theme.font.replace("16px", "9px")

    private var nextIdentity = 0

    private fun primitive(
        label: String,
        kind: WebPresentation.Kind,
        style: TextStyle,
        enabled: Boolean,
        width: Int?,
        modifier: Modifier,
        key: ElementKey<*>?,
        font: String = resources.defaultFont?.availableCss ?: theme.font,
    ): Element {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val context = checkNotNull(canvas.getContext("2d") as? CanvasRenderingContext2D)
        context.font = font
        val presentation = WebPresentation(0, kind, label, enabled, style, font = font)
        val measured = ceil(context.measureText(presentation.displayLabel).width).toInt()
        val size =
            IntSize(
                width ?: measured,
                if (kind == WebPresentation.Kind.Button) {
                    32
                } else if (resources.defaultFont?.availableCss != null) {
                    9
                } else {
                    24
                },
            )
        return WebPrimitiveElement(presentation, size, ::allocateIdentity, modifier, key)
    }

    /**
     * Allocates a host-local presentation identity when a retained node or a replacement editor document needs a native element.
     */
    internal fun allocateIdentity(): Int {
        check(nextIdentity < Int.MAX_VALUE) { "Web node identity space was exhausted." }
        nextIdentity += 1
        return nextIdentity
    }

    private val unavailableImage = createDrawImage(IntSize.Zero, intArrayOf())

    private fun DrawImage.hasCenter(border: Insets): Boolean = border.left + border.right < size.width && border.top + border.bottom < size.height

    /**
     * Resolves immutable resource pixels without doing I/O during evaluation.
     */
    internal fun resolveImage(source: ImageSource): DrawImage =
        when (source) {
            is ImageSource.Pixels -> source.image
            is ImageSource.Resource -> resources.images[source.id] ?: unavailableImage
        }

    private fun fontOf(text: UiText): String {
        var current = text
        var font: ResourceId? = null
        while (current is UiText.WithFont) {
            font = current.font
            current = current.text
        }
        return font?.let(::resolveFont) ?: resources.defaultFont?.availableCss ?: theme.font
    }
}

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.ImageScale
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.component.TabSelectionIndicator
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TextInputAppearance
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.actionDispatcher
import dev.s7a.strata.modifier.actionDispatcherFor
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontBackendFactory
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontEngine
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontSnapshot
import dev.s7a.strata.spi.ComponentEvaluator
import dev.s7a.strata.spi.ComponentRuntime
import dev.s7a.strata.spi.ComponentRuntimeBridge
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.TooltipModifier
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextWrap
import dev.s7a.strata.text.UiText
import java.io.IOException

/**
 * Owns profile construction, host-lifetime resource-image resolution, retained evaluation, and dynamically scoped component dispatch.
 */
@OptIn(InternalStrataRuntimeApi::class)
@Suppress("TooManyFunctions") // These operations share one profile/context ownership boundary.
internal object MinecraftProfileImplementation {
    private val unavailableImage = createDrawImage(IntSize.Zero, intArrayOf())

    private fun DrawImage.hasCenter(border: Insets): Boolean = border.left + border.right < size.width && border.top + border.bottom < size.height

    /**
     * Creates one complete immutable profile through a callback-lifetime builder.
     *
     * @param content declaration callback invoked synchronously on the calling thread.
     * @return a complete immutable profile.
     * @throws IllegalArgumentException when declarations are invalid, duplicated, or incomplete.
     * @throws Throwable when [content] fails; the exact callback failure escapes unchanged.
     */
    @JvmSynthetic
    fun create(content: MinecraftUiProfileBuilder.() -> Unit): MinecraftUiProfile = build(Any(), content)

    /**
     * Recognizes only this builder's validation failures, even when content creates another profile.
     */
    @JvmSynthetic
    fun createOrNull(content: MinecraftUiProfileBuilder.() -> Unit): MinecraftUiProfile? {
        val token = Any()
        return try {
            build(token, content)
        } catch (failure: InvalidProfile) {
            if (failure.token !== token) throw failure
            null
        }
    }

    private fun build(
        token: Any,
        content: MinecraftUiProfileBuilder.() -> Unit,
    ): MinecraftUiProfile {
        val builder = Builder(token)
        return try {
            builder.content()
            builder.snapshot()
        } finally {
            builder.close()
        }
    }

    /**
     * Creates a caller-owned evaluator for direct retained-tree construction.
     *
     * The returned lambda retains its profile and content callback for its own lifetime.
     * Screen hosts use the content-free overload so core can release application captures independently of presentation resources.
     *
     * @param profile complete profile produced by this runtime.
     * @param content transferred application callback.
     * @param platform optional borrowed version services.
     * @return an owner-thread reusable element evaluator.
     */
    @JvmSynthetic
    fun createEvaluator(
        profile: MinecraftUiProfile,
        content: UiScope.() -> Unit,
        platform: MinecraftUiPlatform? = null,
        textRenderer: MinecraftTextRenderer,
    ): () -> Element =
        when (profile) {
            is ProfileSnapshot -> Evaluator.create(profile, platform, textRenderer).let { evaluator -> { evaluator(content) } }
        }

    /**
     * Creates reusable owner-thread component resources without capturing application content.
     * The core session owns the application callback separately and releases it before node cleanup.
     * The host retains this evaluator through detachment and releases its profile and resources at terminal cleanup.
     *
     * @param profile complete immutable profile.
     * @param platform optional borrowed host services.
     * @param textRenderer borrowed host-owned text renderer.
     * @return evaluator accepting each synchronous declarative callback without retaining it.
     */
    @JvmSynthetic
    fun createEvaluator(
        profile: MinecraftUiProfile,
        platform: MinecraftUiPlatform?,
        textRenderer: MinecraftTextRenderer,
    ): (UiScope.() -> Unit) -> Element =
        when (profile) {
            is ProfileSnapshot -> Evaluator.create(profile, platform, textRenderer)
        }

    /**
     * Opens a host-owned text service from immutable profile data on the calling thread.
     * The returned service must be closed after the host tree and is never stored in the profile.
     *
     * @param profile immutable profile produced by this runtime.
     * @param backend optional backend factory required by resource-font profiles.
     * @param translate optional owner-thread client translation lookup, released with the host.
     * @return independently owned text service.
     * @throws IllegalArgumentException when a resource-font profile has no backend factory.
     * @throws Throwable when native backend initialization fails.
     */
    @JvmSynthetic
    fun createTextRenderer(
        profile: MinecraftUiProfile,
        backend: MinecraftFontBackendFactory?,
        translate: ((UiText.Translated) -> String?)? = null,
    ): MinecraftTextRenderer =
        when (profile) {
            is ProfileSnapshot -> {
                val fonts = profile.fonts
                if (fonts == null) {
                    MinecraftTextRenderer.legacy(profile.glyphSnapshot(), translate)
                } else {
                    val factory = requireNotNull(backend) { "Resource fonts require a CPU font backend factory." }
                    MinecraftTextRenderer.fonts(MinecraftFontEngine(fonts, factory), translate)
                }
            }
        }

    /**
     * Releases the profile and borrowed service references of a content-free evaluator.
     *
     * The operation is owner-thread confined and idempotent after an earlier release.
     *
     * @param evaluator evaluator whose captured profile and application callback are released.
     * @throws IllegalStateException when the evaluator is foreign or release runs from another thread.
     */
    @JvmSynthetic
    fun releaseEvaluator(evaluator: (UiScope.() -> Unit) -> Element) {
        check(evaluator is Evaluator) { "Minecraft content evaluator was not created by this runtime." }
        evaluator.release()
    }

    /**
     * Releases the host-lifetime resource-image resolver owned by an evaluator created by [createEvaluator].
     *
     * The operation is owner-thread confined and idempotent after an earlier resource release.
     * It invalidates every retained evaluator sharing the resolver and clears all memoized image identities.
     *
     * @param evaluator evaluator whose host-lifetime resource resolver is released.
     * @throws IllegalStateException when the evaluator is foreign or release runs from another thread.
     */
    @JvmSynthetic
    fun releaseEvaluatorResources(evaluator: (UiScope.() -> Unit) -> Element) {
        check(evaluator is Evaluator) { "Minecraft content evaluator was not created by this runtime." }
        evaluator.releaseResources()
    }

    private class InvalidProfile(
        val token: Any,
        message: String,
    ) : IllegalArgumentException(message)

    @Suppress("TooManyFunctions")
    private class Builder(
        private val token: Any,
    ) : MinecraftUiProfileBuilder {
        private inline fun validateAsset(
            valid: Boolean,
            message: () -> String,
        ) {
            if (valid.not()) throw InvalidProfile(token, message())
        }

        private inline fun <T : Any> requireAsset(
            asset: T?,
            message: () -> String,
        ): T = asset ?: throw InvalidProfile(token, message())

        private val ownerThread = Thread.currentThread()
        private val menuSize = IntSize(16, 16)
        private val containerSize = IntSize(256, 256)
        private val slotHighlightSize = IntSize(24, 24)
        private val glyphSize = IntSize(8, 8)
        private val buttonSize = IntSize(200, 20)
        private val listSeparatorSize = IntSize(32, 2)
        private val scrollbarSize = IntSize(6, 32)
        private val checkboxSize = IntSize(20, 20)
        private val sliderHandleSize = IntSize(8, 20)
        private val loadingIndicatorSize = IntSize(5, 6)
        private val progressBarBorderSize = IntSize(12, 12)
        private val progressBarFillSize = IntSize(6, 6)
        private val tooltipSpriteSize = IntSize(100, 100)
        private val glyphRange = 0x21..0x7E
        private val transparentWhite = ArgbColor(0x00FFFFFF)
        private val opaqueWhite = ArgbColor(-1)
        private val normalShadowColor = ArgbColor(-0xC0C0C1)
        private val inactiveForegroundColor = ArgbColor(-0x5F5F60)
        private val inactiveShadowColor = ArgbColor(-0xD7D7D8)
        private val textFieldForegroundColor = ArgbColor(-0x1F1F20)
        private val textFieldShadowColor = ArgbColor(-0xC7C7C8)
        private val textFieldDisabledForegroundColor = ArgbColor(-0x8F8F90)
        private val textFieldDisabledShadowColor = ArgbColor(-0xE3E3E4)
        private val containerForegroundColor = ArgbColor(-0xBFBFC0)
        private val glyphs = LinkedHashMap<Int, MinecraftGlyphSnapshot>()
        private var fonts: MinecraftFontSnapshot? = null
        private var active = true
        private var menu: DrawImage? = null
        private var containerBackground: DrawImage? = null
        private var slotHighlightBack: DrawImage? = null
        private var slotHighlightFront: DrawImage? = null
        private var listBackground: DrawImage? = null
        private var listHeaderSeparator: DrawImage? = null
        private var listFooterSeparator: DrawImage? = null
        private var scrollbarBackground: DrawImage? = null
        private var scrollbarThumb: DrawImage? = null
        private var checkbox: DrawImage? = null
        private var checkboxHighlighted: DrawImage? = null
        private var checkboxSelected: DrawImage? = null
        private var checkboxSelectedHighlighted: DrawImage? = null
        private var slider: MinecraftButtonSpriteSnapshot? = null
        private var sliderHighlighted: MinecraftButtonSpriteSnapshot? = null
        private var sliderHandle: DrawImage? = null
        private var sliderHandleHighlighted: DrawImage? = null
        private var loadingIndicator: DrawImage? = null
        private var progressBarBorder: DrawImage? = null
        private var progressBarFill: DrawImage? = null
        private var progressBarFull: DrawImage? = null
        private var horizontalProgressBar: MinecraftProgressBarStyle.Horizontal? = null
        private var tooltipBackground: DrawImage? = null
        private var tooltipFrame: DrawImage? = null
        private var legacyTooltip: MinecraftTooltipStyle.Legacy? = null
        private var normalTextField: DrawImage? = null
        private var highlightedTextField: DrawImage? = null
        private var normalButton: MinecraftButtonSpriteSnapshot? = null
        private var highlightedButton: MinecraftButtonSpriteSnapshot? = null
        private var disabledButton: MinecraftButtonSpriteSnapshot? = null

        override fun fonts(snapshot: MinecraftFontSnapshot) {
            checkUsable()
            validateAsset(fonts == null && glyphs.isEmpty()) { "Resource fonts and compatibility glyph declarations cannot be mixed or repeated." }
            fonts = snapshot
        }

        override fun menuBackground(image: DrawImage) {
            checkUsable()
            validateAsset(menu == null) { "Menu background was already declared." }
            validateAsset(image.size == menuSize) {
                "Menu background must be 16 by 16 pixels."
            }
            menu = image
        }

        override fun loadingIndicator(image: DrawImage) {
            checkUsable()
            validateAsset(loadingIndicator == null) { "LoadingIndicator sprite was already declared." }
            validateAsset(image.size == loadingIndicatorSize) { "LoadingIndicator sprite must be 5 by 6 pixels." }
            loadingIndicator = image
        }

        override fun progressBarBorder(image: DrawImage) {
            checkUsable()
            validateAsset(horizontalProgressBar == null) { "Horizontal ProgressBar sprites were already declared." }
            validateAsset(progressBarBorder == null) { "ProgressBar border sprite was already declared." }
            validateAsset(image.size == progressBarBorderSize) { "ProgressBar border sprite must be 12 by 12 pixels." }
            progressBarBorder = image
        }

        override fun progressBarFill(image: DrawImage) {
            checkUsable()
            validateAsset(horizontalProgressBar == null) { "Horizontal ProgressBar sprites were already declared." }
            validateAsset(progressBarFill == null) { "ProgressBar fill sprite was already declared." }
            validateAsset(image.size == progressBarFillSize) { "ProgressBar fill sprite must be 6 by 6 pixels." }
            progressBarFill = image
        }

        override fun progressBarFull(image: DrawImage) {
            checkUsable()
            validateAsset(horizontalProgressBar == null) { "Horizontal ProgressBar sprites were already declared." }
            validateAsset(progressBarFull == null) { "Completed ProgressBar fill sprite was already declared." }
            validateAsset(image.size == progressBarFillSize) { "Completed ProgressBar fill sprite must be 6 by 6 pixels." }
            progressBarFull = image
        }

        override fun horizontalProgressBar(
            background: DrawImage,
            fill: DrawImage,
        ) {
            checkUsable()
            validateAsset(progressBarBorder == null && progressBarFill == null && progressBarFull == null) {
                "Bundle ProgressBar sprites were already declared."
            }
            validateAsset(horizontalProgressBar == null) { "Horizontal ProgressBar sprites were already declared." }
            validateAsset(0 < background.size.width && 0 < background.size.height) { "Horizontal ProgressBar sprites must be nonempty." }
            validateAsset(background.size == fill.size) { "Horizontal ProgressBar sprites must have equal sizes." }
            horizontalProgressBar = MinecraftProgressBarStyle.Horizontal(background, fill)
        }

        override fun tooltipBackground(image: DrawImage) {
            checkUsable()
            validateAsset(legacyTooltip == null) { "Legacy tooltip colors were already declared." }
            validateAsset(tooltipBackground == null) { "Tooltip background sprite was already declared." }
            validateAsset(image.size == tooltipSpriteSize) { "Tooltip background sprite must be 100 by 100 pixels." }
            tooltipBackground = image
        }

        override fun tooltipFrame(image: DrawImage) {
            checkUsable()
            validateAsset(legacyTooltip == null) { "Legacy tooltip colors were already declared." }
            validateAsset(tooltipFrame == null) { "Tooltip frame sprite was already declared." }
            validateAsset(image.size == tooltipSpriteSize) { "Tooltip frame sprite must be 100 by 100 pixels." }
            tooltipFrame = image
        }

        override fun legacyTooltip(
            backgroundColor: ArgbColor,
            borderTop: ArgbColor,
            borderBottom: ArgbColor,
        ) {
            checkUsable()
            validateAsset(tooltipBackground == null && tooltipFrame == null) { "Tooltip sprites were already declared." }
            validateAsset(legacyTooltip == null) { "Legacy tooltip colors were already declared." }
            legacyTooltip = MinecraftTooltipStyle.Legacy(backgroundColor, borderTop, borderBottom)
        }

        override fun containerBackground(image: DrawImage) {
            checkUsable()
            validateAsset(containerBackground == null) { "Container background was already declared." }
            validateAsset(image.size == containerSize) { "Container background must be 256 by 256 pixels." }
            containerBackground = image
        }

        override fun slotHighlightBack(image: DrawImage) {
            checkUsable()
            validateAsset(slotHighlightBack == null) { "Slot back highlight was already declared." }
            validateAsset(image.size == slotHighlightSize) { "Slot highlights must be 24 by 24 pixels." }
            slotHighlightBack = image
        }

        override fun slotHighlightFront(image: DrawImage) {
            checkUsable()
            validateAsset(slotHighlightFront == null) { "Slot front highlight was already declared." }
            validateAsset(image.size == slotHighlightSize) { "Slot highlights must be 24 by 24 pixels." }
            slotHighlightFront = image
        }

        override fun listBackground(image: DrawImage) {
            checkUsable()
            validateAsset(listBackground == null) { "List background was already declared." }
            validateAsset(image.size == menuSize) { "List background must be 16 by 16 pixels." }
            listBackground = image
        }

        override fun listHeaderSeparator(image: DrawImage) {
            checkUsable()
            validateAsset(listHeaderSeparator == null) { "List header separator was already declared." }
            validateAsset(image.size == listSeparatorSize) { "List header separator must be 32 by 2 pixels." }
            listHeaderSeparator = image
        }

        override fun listFooterSeparator(image: DrawImage) {
            checkUsable()
            validateAsset(listFooterSeparator == null) { "List footer separator was already declared." }
            validateAsset(image.size == listSeparatorSize) { "List footer separator must be 32 by 2 pixels." }
            listFooterSeparator = image
        }

        override fun scrollbarBackground(image: DrawImage) {
            checkUsable()
            validateAsset(scrollbarBackground == null) { "Scrollbar background was already declared." }
            validateAsset(image.size == scrollbarSize) { "Scrollbar background must be 6 by 32 pixels." }
            scrollbarBackground = image
        }

        override fun scrollbarThumb(image: DrawImage) {
            checkUsable()
            validateAsset(scrollbarThumb == null) { "Scrollbar thumb was already declared." }
            validateAsset(image.size == scrollbarSize) { "Scrollbar thumb must be 6 by 32 pixels." }
            scrollbarThumb = image
        }

        override fun checkbox(image: DrawImage) {
            checkUsable()
            validateAsset(checkbox == null) { "Checkbox sprite was already declared." }
            validateAsset(image.size == checkboxSize) { "Checkbox sprites must be 20 by 20 pixels." }
            checkbox = image
        }

        override fun checkboxHighlighted(image: DrawImage) {
            checkUsable()
            validateAsset(checkboxHighlighted == null) { "Highlighted Checkbox sprite was already declared." }
            validateAsset(image.size == checkboxSize) { "Checkbox sprites must be 20 by 20 pixels." }
            checkboxHighlighted = image
        }

        override fun checkboxSelected(image: DrawImage) {
            checkUsable()
            validateAsset(checkboxSelected == null) { "Selected Checkbox sprite was already declared." }
            validateAsset(image.size == checkboxSize) { "Checkbox sprites must be 20 by 20 pixels." }
            checkboxSelected = image
        }

        override fun checkboxSelectedHighlighted(image: DrawImage) {
            checkUsable()
            validateAsset(checkboxSelectedHighlighted == null) { "Selected highlighted Checkbox sprite was already declared." }
            validateAsset(image.size == checkboxSize) { "Checkbox sprites must be 20 by 20 pixels." }
            checkboxSelectedHighlighted = image
        }

        override fun slider(image: DrawImage) {
            slider(image, 1, NineSliceCenterMode.Tiled)
        }

        override fun slider(
            image: DrawImage,
            border: Int,
            centerMode: NineSliceCenterMode,
        ) {
            checkUsable()
            validateAsset(slider == null) { "Slider sprite was already declared." }
            slider = createHorizontalWidgetSprite(image, border, centerMode, "Slider")
        }

        override fun sliderHighlighted(image: DrawImage) {
            sliderHighlighted(image, 1, NineSliceCenterMode.Tiled)
        }

        override fun sliderHighlighted(
            image: DrawImage,
            border: Int,
            centerMode: NineSliceCenterMode,
        ) {
            checkUsable()
            validateAsset(sliderHighlighted == null) { "Highlighted Slider sprite was already declared." }
            sliderHighlighted = createHorizontalWidgetSprite(image, border, centerMode, "Highlighted Slider")
        }

        override fun sliderHandle(image: DrawImage) {
            checkUsable()
            validateAsset(sliderHandle == null) { "Slider handle sprite was already declared." }
            validateAsset(image.size == sliderHandleSize) { "Slider handle sprites must be 8 by 20 pixels." }
            sliderHandle = image
        }

        override fun sliderHandleHighlighted(image: DrawImage) {
            checkUsable()
            validateAsset(sliderHandleHighlighted == null) { "Highlighted Slider handle sprite was already declared." }
            validateAsset(image.size == sliderHandleSize) { "Slider handle sprites must be 8 by 20 pixels." }
            sliderHandleHighlighted = image
        }

        override fun textFieldNormal(image: DrawImage) {
            checkUsable()
            validateAsset(normalTextField == null) { "Normal TextField sprite was already declared." }
            validateAsset(image.size == buttonSize) { "TextField sprites must be 200 by 20 pixels." }
            normalTextField = image
        }

        override fun textFieldHighlighted(image: DrawImage) {
            checkUsable()
            validateAsset(highlightedTextField == null) { "Highlighted TextField sprite was already declared." }
            validateAsset(image.size == buttonSize) { "TextField sprites must be 200 by 20 pixels." }
            highlightedTextField = image
        }

        override fun printableAsciiGlyph(
            codePoint: Int,
            mask: DrawImage,
        ) {
            checkUsable()
            validateAsset(fonts == null) { "Resource fonts and compatibility glyph declarations cannot be mixed." }
            validateAsset(codePoint in glyphRange) {
                "Glyph code point must be U+0021 through U+007E."
            }
            validateAsset((codePoint in glyphs).not()) { "Glyph code point was already declared." }
            validateAsset(mask.size == glyphSize) {
                "Glyph mask must be 8 by 8 pixels."
            }
            glyphs[codePoint] = createGlyph(mask)
        }

        override fun buttonNormal(
            image: DrawImage,
            border: Int,
            centerMode: NineSliceCenterMode,
        ) {
            checkUsable()
            validateAsset(normalButton == null) { "Normal Button sprite was already declared." }
            normalButton = createHorizontalWidgetSprite(image, border, centerMode, "Normal Button")
        }

        override fun buttonHighlighted(
            image: DrawImage,
            border: Int,
            centerMode: NineSliceCenterMode,
        ) {
            checkUsable()
            validateAsset(highlightedButton == null) { "Highlighted Button sprite was already declared." }
            highlightedButton = createHorizontalWidgetSprite(image, border, centerMode, "Highlighted Button")
        }

        override fun buttonDisabled(
            image: DrawImage,
            border: Int,
            centerMode: NineSliceCenterMode,
        ) {
            checkUsable()
            validateAsset(disabledButton == null) { "Disabled Button sprite was already declared." }
            disabledButton = createHorizontalWidgetSprite(image, border, centerMode, "Disabled Button")
        }

        fun snapshot(): ProfileSnapshot {
            checkUsable()
            if (fonts == null) {
                validateAsset(glyphs.size == glyphRange.count()) { "Every U+0021 through U+007E glyph must be declared." }
                for (codePoint in glyphRange) {
                    validateAsset(codePoint in glyphs) { "Every U+0021 through U+007E glyph must be declared." }
                }
            }
            return ProfileSnapshot.create(
                menuBackground = requireAsset(menu) { "Menu background must be declared." },
                containerBackground = requireAsset(containerBackground) { "Container background must be declared." },
                slotHighlightBack = requireAsset(slotHighlightBack) { "Slot back highlight must be declared." },
                slotHighlightFront = requireAsset(slotHighlightFront) { "Slot front highlight must be declared." },
                listBackground = requireAsset(listBackground) { "List background must be declared." },
                listHeaderSeparator = requireAsset(listHeaderSeparator) { "List header separator must be declared." },
                listFooterSeparator = requireAsset(listFooterSeparator) { "List footer separator must be declared." },
                scrollbarBackground = requireAsset(scrollbarBackground) { "Scrollbar background must be declared." },
                scrollbarThumb = requireAsset(scrollbarThumb) { "Scrollbar thumb must be declared." },
                checkbox = requireAsset(checkbox) { "Checkbox sprite must be declared." },
                checkboxHighlighted = requireAsset(checkboxHighlighted) { "Highlighted Checkbox sprite must be declared." },
                checkboxSelected = requireAsset(checkboxSelected) { "Selected Checkbox sprite must be declared." },
                checkboxSelectedHighlighted = requireAsset(checkboxSelectedHighlighted) { "Selected highlighted Checkbox sprite must be declared." },
                slider = requireAsset(slider) { "Slider sprite must be declared." },
                sliderHighlighted = requireAsset(sliderHighlighted) { "Highlighted Slider sprite must be declared." },
                sliderHandle = requireAsset(sliderHandle) { "Slider handle sprite must be declared." },
                sliderHandleHighlighted = requireAsset(sliderHandleHighlighted) { "Highlighted Slider handle sprite must be declared." },
                loadingIndicator = requireAsset(loadingIndicator) { "LoadingIndicator sprite must be declared." },
                progressBarStyle = createProgressBarStyle(),
                tooltipStyle = createTooltipStyle(),
                normalTextField = requireAsset(normalTextField) { "Normal TextField sprite must be declared." },
                highlightedTextField = requireAsset(highlightedTextField) { "Highlighted TextField sprite must be declared." },
                glyphs = glyphs,
                fonts = fonts,
                normalButton = requireAsset(normalButton) { "Normal Button sprite must be declared." },
                highlightedButton = requireAsset(highlightedButton) { "Highlighted Button sprite must be declared." },
                disabledButton = requireAsset(disabledButton) { "Disabled Button sprite must be declared." },
            )
        }

        fun close() {
            active = false
            glyphs.clear()
            fonts = null
            menu = null
            containerBackground = null
            slotHighlightBack = null
            slotHighlightFront = null
            listBackground = null
            listHeaderSeparator = null
            listFooterSeparator = null
            scrollbarBackground = null
            scrollbarThumb = null
            checkbox = null
            checkboxHighlighted = null
            checkboxSelected = null
            checkboxSelectedHighlighted = null
            slider = null
            sliderHighlighted = null
            sliderHandle = null
            sliderHandleHighlighted = null
            loadingIndicator = null
            progressBarBorder = null
            progressBarFill = null
            progressBarFull = null
            horizontalProgressBar = null
            tooltipBackground = null
            tooltipFrame = null
            legacyTooltip = null
            normalTextField = null
            highlightedTextField = null
            normalButton = null
            highlightedButton = null
            disabledButton = null
        }

        private fun checkUsable() {
            check(Thread.currentThread() === ownerThread) { "Minecraft UI profile builder requires its creator thread." }
            check(active) { "Minecraft UI profile builder is closed." }
        }

        private fun createGlyph(mask: DrawImage): MinecraftGlyphSnapshot {
            val pixels = mask.copyArgb()
            val normalShadow = IntArray(pixels.size)
            val normalForeground = IntArray(pixels.size)
            val inactiveShadow = IntArray(pixels.size)
            val inactiveForeground = IntArray(pixels.size)
            val textFieldShadow = IntArray(pixels.size)
            val textFieldForeground = IntArray(pixels.size)
            val textFieldDisabledShadow = IntArray(pixels.size)
            val textFieldDisabledForeground = IntArray(pixels.size)
            val containerForeground = IntArray(pixels.size)
            var rightmost = -1
            for (index in pixels.indices) {
                when (ArgbColor(pixels[index])) {
                    transparentWhite -> {
                        normalShadow[index] = transparentWhite.value
                        normalForeground[index] = transparentWhite.value
                        inactiveShadow[index] = transparentWhite.value
                        inactiveForeground[index] = transparentWhite.value
                        textFieldShadow[index] = transparentWhite.value
                        textFieldForeground[index] = transparentWhite.value
                        textFieldDisabledShadow[index] = transparentWhite.value
                        textFieldDisabledForeground[index] = transparentWhite.value
                        containerForeground[index] = transparentWhite.value
                    }

                    opaqueWhite -> {
                        val x = index % glyphSize.width
                        if (rightmost < x) rightmost = x
                        normalShadow[index] = normalShadowColor.value
                        normalForeground[index] = opaqueWhite.value
                        inactiveShadow[index] = inactiveShadowColor.value
                        inactiveForeground[index] = inactiveForegroundColor.value
                        textFieldShadow[index] = textFieldShadowColor.value
                        textFieldForeground[index] = textFieldForegroundColor.value
                        textFieldDisabledShadow[index] = textFieldDisabledShadowColor.value
                        textFieldDisabledForeground[index] = textFieldDisabledForegroundColor.value
                        containerForeground[index] = containerForegroundColor.value
                    }

                    else -> {
                        throw InvalidProfile(token, "Glyph masks must contain only transparent white or opaque white pixels.")
                    }
                }
            }
            return MinecraftGlyphSnapshot.create(
                advance = Math.addExact(rightmost, 2),
                normalShadow = createDrawImage(glyphSize, normalShadow),
                normalForeground = createDrawImage(glyphSize, normalForeground),
                inactiveShadow = createDrawImage(glyphSize, inactiveShadow),
                inactiveForeground = createDrawImage(glyphSize, inactiveForeground),
                textFieldShadow = createDrawImage(glyphSize, textFieldShadow),
                textFieldForeground = createDrawImage(glyphSize, textFieldForeground),
                textFieldDisabledShadow = createDrawImage(glyphSize, textFieldDisabledShadow),
                textFieldDisabledForeground = createDrawImage(glyphSize, textFieldDisabledForeground),
                containerForeground = createDrawImage(glyphSize, containerForeground),
            )
        }

        private fun createProgressBarStyle(): MinecraftProgressBarStyle {
            horizontalProgressBar?.let { style ->
                validateAsset(progressBarBorder == null && progressBarFill == null && progressBarFull == null) {
                    "A profile cannot mix horizontal and bundle ProgressBar sprites."
                }
                return style
            }
            return MinecraftProgressBarStyle.Bundle(
                requireAsset(progressBarBorder) { "ProgressBar border sprite must be declared." },
                requireAsset(progressBarFill) { "ProgressBar fill sprite must be declared." },
                requireAsset(progressBarFull) { "Completed ProgressBar fill sprite must be declared." },
            )
        }

        private fun createTooltipStyle(): MinecraftTooltipStyle {
            legacyTooltip?.let { style ->
                validateAsset(tooltipBackground == null && tooltipFrame == null) {
                    "A profile cannot mix legacy tooltip colors and tooltip sprites."
                }
                return style
            }
            return MinecraftTooltipStyle.Sprites(
                requireAsset(tooltipBackground) { "Tooltip background sprite must be declared." },
                requireAsset(tooltipFrame) { "Tooltip frame sprite must be declared." },
            )
        }

        private fun createHorizontalWidgetSprite(
            image: DrawImage,
            border: Int,
            centerMode: NineSliceCenterMode,
            label: String,
        ): MinecraftButtonSpriteSnapshot {
            validateAsset(image.size == buttonSize) {
                "$label sprites must be 200 by 20 pixels."
            }
            validateAsset(0 < border) { "$label sprite border must be positive." }
            validateAsset(border < buttonSize.width / 2) {
                "$label sprite borders must leave a nonempty source center."
            }
            return MinecraftButtonSpriteSnapshot.create(image, border, centerMode)
        }
    }

    private class ProfileSnapshot private constructor(
        val menuBackground: DrawImage,
        val containerBackground: DrawImage,
        val slotHighlightBack: DrawImage,
        val slotHighlightFront: DrawImage,
        val listBackground: DrawImage,
        val listHeaderSeparator: DrawImage,
        val listFooterSeparator: DrawImage,
        val scrollbarBackground: DrawImage,
        val scrollbarThumb: DrawImage,
        val checkbox: DrawImage,
        val checkboxHighlighted: DrawImage,
        val checkboxSelected: DrawImage,
        val checkboxSelectedHighlighted: DrawImage,
        val slider: MinecraftButtonSpriteSnapshot,
        val sliderHighlighted: MinecraftButtonSpriteSnapshot,
        val sliderHandle: DrawImage,
        val sliderHandleHighlighted: DrawImage,
        val loadingIndicator: DrawImage,
        val progressBarStyle: MinecraftProgressBarStyle,
        val tooltipStyle: MinecraftTooltipStyle,
        val normalTextField: DrawImage,
        val highlightedTextField: DrawImage,
        glyphs: Map<Int, MinecraftGlyphSnapshot>,
        val fonts: MinecraftFontSnapshot?,
        val normalButton: MinecraftButtonSpriteSnapshot,
        val highlightedButton: MinecraftButtonSpriteSnapshot,
        val disabledButton: MinecraftButtonSpriteSnapshot,
    ) : MinecraftUiProfile {
        private val glyphs = glyphs.toMap()

        fun glyphSnapshot(): Map<Int, MinecraftGlyphSnapshot> = glyphs

        companion object {
            /**
             * Creates one private complete profile snapshot.
             *
             * @param menuBackground immutable menu image.
             * @param containerBackground immutable generic-container image.
             * @param slotHighlightBack immutable back-highlight image.
             * @param slotHighlightFront immutable front-highlight image.
             * @param glyphs complete printable-ASCII glyph map.
             * @param listBackground immutable menu-list background image.
             * @param listHeaderSeparator immutable menu-list header separator.
             * @param listFooterSeparator immutable menu-list footer separator.
             * @param scrollbarBackground immutable scrollbar-track sprite.
             * @param scrollbarThumb immutable scrollbar-thumb sprite.
             * @param normalTextField normal TextField sprite.
             * @param highlightedTextField focused TextField sprite.
             * @param normalButton normal sprite policy.
             * @param highlightedButton highlighted sprite policy.
             * @param disabledButton disabled sprite policy.
             * @return a private immutable profile implementation.
             */
            @JvmSynthetic
            fun create(
                menuBackground: DrawImage,
                containerBackground: DrawImage,
                slotHighlightBack: DrawImage,
                slotHighlightFront: DrawImage,
                listBackground: DrawImage,
                listHeaderSeparator: DrawImage,
                listFooterSeparator: DrawImage,
                scrollbarBackground: DrawImage,
                scrollbarThumb: DrawImage,
                checkbox: DrawImage,
                checkboxHighlighted: DrawImage,
                checkboxSelected: DrawImage,
                checkboxSelectedHighlighted: DrawImage,
                slider: MinecraftButtonSpriteSnapshot,
                sliderHighlighted: MinecraftButtonSpriteSnapshot,
                sliderHandle: DrawImage,
                sliderHandleHighlighted: DrawImage,
                loadingIndicator: DrawImage,
                progressBarStyle: MinecraftProgressBarStyle,
                tooltipStyle: MinecraftTooltipStyle,
                normalTextField: DrawImage,
                highlightedTextField: DrawImage,
                glyphs: Map<Int, MinecraftGlyphSnapshot>,
                fonts: MinecraftFontSnapshot?,
                normalButton: MinecraftButtonSpriteSnapshot,
                highlightedButton: MinecraftButtonSpriteSnapshot,
                disabledButton: MinecraftButtonSpriteSnapshot,
            ): ProfileSnapshot =
                ProfileSnapshot(
                    menuBackground,
                    containerBackground,
                    slotHighlightBack,
                    slotHighlightFront,
                    listBackground,
                    listHeaderSeparator,
                    listFooterSeparator,
                    scrollbarBackground,
                    scrollbarThumb,
                    checkbox,
                    checkboxHighlighted,
                    checkboxSelected,
                    checkboxSelectedHighlighted,
                    slider,
                    sliderHighlighted,
                    sliderHandle,
                    sliderHandleHighlighted,
                    loadingIndicator,
                    progressBarStyle,
                    tooltipStyle,
                    normalTextField,
                    highlightedTextField,
                    glyphs,
                    fonts,
                    normalButton,
                    highlightedButton,
                    disabledButton,
                )
        }
    }

    private class Context private constructor(
        initialProfile: ProfileSnapshot,
        initialPlatform: MinecraftUiPlatform?,
        initialTextRenderer: MinecraftTextRenderer,
        initialResourceImages: ResourceImages,
    ) : ComponentRuntime {
        private val ownerThread = Thread.currentThread()
        private var profile: ProfileSnapshot? = initialProfile
        private var platform: MinecraftUiPlatform? = initialPlatform
        private var textRenderer: MinecraftTextRenderer? = initialTextRenderer
        private var resourceImages: ResourceImages? = initialResourceImages

        override fun retainEvaluator(): ComponentEvaluator {
            val retainedProfile = requireProfile()
            val retainedPlatform = platform
            val retainedTextRenderer = requireTextRenderer()
            val retainedResourceImages = requireResourceImages()
            val evaluatorOwner = ownerThread
            return ComponentEvaluator { deferredContent ->
                check(Thread.currentThread() === evaluatorOwner) {
                    "Deferred Minecraft component evaluation must run on its owner thread."
                }
                val context = create(retainedProfile, retainedPlatform, retainedTextRenderer, retainedResourceImages)
                try {
                    ComponentRuntimeBridge.evaluate(context, deferredContent)
                } finally {
                    context.close()
                }
            }
        }

        override fun loadingIndicator(
            size: IntSize,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = MinecraftLoadingIndicatorElement.create(requireProfile().loadingIndicator, size, modifier, key)

        override fun progressBar(
            progress: Double,
            size: IntSize,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            return MinecraftProgressBarElement.create(
                currentProfile.progressBarStyle,
                progress,
                size,
                modifier,
                key,
            )
        }

        override fun tooltip(
            modifier: Modifier,
            text: UiText,
            delayMillis: Long,
        ): Modifier = tooltip(modifier, text, true, delayMillis)

        override fun tooltip(
            modifier: Modifier,
            text: UiText,
            decorated: Boolean,
            delayMillis: Long,
        ): Modifier =
            tooltip(
                modifier,
                createMinecraftTextElement(requireTextRenderer().create(text, TextStyle.Normal), Modifier, null, clipOverhang = true),
                decorated,
                delayMillis,
            )

        override fun tooltip(
            modifier: Modifier,
            content: Element,
            decorated: Boolean,
            delayMillis: Long,
        ): Modifier = modifier.then(TooltipModifier(createMinecraftTooltipContent(content, requireProfile().tooltipStyle, decorated), delayMillis))

        override fun checkbox(
            label: UiText,
            state: CheckboxState,
            width: Int,
            enabled: Boolean,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            require(0 < width) { "Minecraft Checkbox width must be positive." }
            val normalText = requireTextRenderer().create(label, TextStyle.Normal)
            val inactiveText = requireTextRenderer().create(label, TextStyle.Inactive)
            return createMinecraftCheckboxElement(
                normal = currentProfile.checkbox,
                highlighted = currentProfile.checkboxHighlighted,
                selected = currentProfile.checkboxSelected,
                selectedHighlighted = currentProfile.checkboxSelectedHighlighted,
                normalText = normalText,
                inactiveText = inactiveText,
                label = normalText.text,
                state = state,
                width = width,
                enabled = enabled,
                actions = modifier.actionDispatcher(),
                modifier = modifier,
                key = key,
            )
        }

        override fun cycleButton(
            state: CycleButtonState<*>,
            labels: List<UiText>,
            width: Int,
            enabled: Boolean,
            modifier: Modifier,
            key: ElementKey<*>?,
            scrollEnabled: Boolean,
        ): Element {
            val currentProfile = requireProfile()
            require(0 < width) { "Minecraft CycleButton width must be positive." }
            require(labels.size == state.values.size) { "CycleButton labels must match its values." }
            val runs =
                labels.map { label ->
                    requireTextRenderer().create(label, TextStyle.Normal) to
                        requireTextRenderer().create(label, TextStyle.Inactive)
                }
            return createMinecraftCycleButtonElement(
                currentProfile.normalButton,
                currentProfile.highlightedButton,
                currentProfile.disabledButton,
                state,
                runs,
                width,
                enabled,
                modifier.actionDispatcherFor(state),
                modifier,
                key,
                scrollEnabled,
            )
        }

        override fun slider(
            label: UiText,
            state: SliderState,
            width: Int,
            enabled: Boolean,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            require(0 < width) { "Minecraft Slider width must be positive." }
            val normalText = requireTextRenderer().create(label, TextStyle.Normal)
            val inactiveText = requireTextRenderer().create(label, TextStyle.Inactive)
            return createMinecraftSliderElement(
                normalTrack = currentProfile.slider,
                highlightedTrack = currentProfile.sliderHighlighted,
                normalHandle = currentProfile.sliderHandle,
                highlightedHandle = currentProfile.sliderHandleHighlighted,
                normalText = normalText,
                inactiveText = inactiveText,
                label = normalText.text,
                state = state,
                width = width,
                enabled = enabled,
                actions = modifier.actionDispatcher(),
                modifier = modifier,
                key = key,
            )
        }

        override fun menuBackground(modifier: Modifier): Modifier = modifier.then(createMinecraftMenuBackgroundModifier(requireProfile().menuBackground))

        override fun containerBackground(
            modifier: Modifier,
            rows: Int,
        ): Modifier = modifier.then(createMinecraftContainerBackgroundModifier(requireProfile().containerBackground, rows))

        override fun slot(
            binding: SlotBinding?,
            highlightable: Boolean,
            item: Element?,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            val currentPlatform = if (binding == null) null else platform
            return createMinecraftSlotElement(
                currentProfile.slotHighlightBack,
                currentProfile.slotHighlightFront,
                highlightable,
                item,
                currentPlatform,
                binding,
                modifier,
                key,
            )
        }

        override fun text(
            text: UiText,
            style: TextStyle,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element =
            createMinecraftTextElement(
                requireTextRenderer().create(text, style),
                modifier,
                key,
            )

        override fun text(
            text: UiText,
            layout: TextLayout,
            style: TextStyle,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element =
            when (layout) {
                TextLayout.SingleLine -> text(text, style, modifier, key)
                is TextLayout.Multiline -> createMinecraftMultilineTextElement(text, requireTextRenderer(), layout, style, modifier, key)
            }

        override fun button(
            label: UiText,
            width: Int,
            enabled: Boolean,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            require(0 < width) { "Minecraft Button width must be positive." }
            val normalText = requireTextRenderer().create(label, TextStyle.Normal)
            val inactiveText = requireTextRenderer().create(label, TextStyle.Inactive)
            return createMinecraftPointerButtonElement(
                currentProfile.normalButton,
                currentProfile.highlightedButton,
                currentProfile.disabledButton,
                normalText,
                inactiveText,
                normalText.text,
                width,
                enabled,
                modifier,
                key,
            )
        }

        override fun textField(
            state: TextFieldState,
            size: IntSize,
            enabled: Boolean,
            style: TextStyle,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = textField(state, size, enabled, style, MinecraftTextRenderer.defaultFont, modifier, key)

        override fun textField(
            state: TextFieldState,
            size: IntSize,
            enabled: Boolean,
            style: TextStyle,
            font: ResourceId,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            return createMinecraftTextFieldElement(
                currentProfile.normalTextField,
                currentProfile.highlightedTextField,
                requireTextRenderer(),
                font,
                state,
                size,
                enabled,
                style,
                modifier,
                key,
            )
        }

        override fun textArea(
            state: TextAreaState,
            viewport: TextAreaViewport,
            enabled: Boolean,
            style: TextStyle,
            wrap: TextWrap,
            lineSpacing: Int,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = textArea(state, viewport, enabled, style, MinecraftTextRenderer.defaultFont, wrap, lineSpacing, modifier, key)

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
        ): Element {
            val currentProfile = requireProfile()
            return createMinecraftTextAreaElement(
                currentProfile.normalTextField,
                currentProfile.highlightedTextField,
                requireTextRenderer(),
                font,
                state,
                viewport,
                enabled,
                style,
                wrap,
                lineSpacing,
                modifier,
                key,
            )
        }

        override fun textField(
            state: TextFieldState,
            size: IntSize,
            appearance: TextInputAppearance,
            enabled: Boolean,
            style: TextStyle,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = textField(state, size, appearance, enabled, style, MinecraftTextRenderer.defaultFont, modifier, key)

        override fun textField(
            state: TextFieldState,
            size: IntSize,
            appearance: TextInputAppearance,
            enabled: Boolean,
            style: TextStyle,
            font: ResourceId,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            return createMinecraftTextFieldElement(
                currentProfile.normalTextField,
                currentProfile.highlightedTextField,
                requireTextRenderer(),
                font,
                state,
                size,
                enabled,
                style,
                modifier,
                key,
                resolveTextInputAppearance(appearance, currentProfile),
            )
        }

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
        ): Element = textArea(state, viewport, appearance, enabled, style, MinecraftTextRenderer.defaultFont, wrap, lineSpacing, modifier, key)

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
        ): Element {
            val currentProfile = requireProfile()
            return createMinecraftTextAreaElement(
                currentProfile.normalTextField,
                currentProfile.highlightedTextField,
                requireTextRenderer(),
                font,
                state,
                viewport,
                enabled,
                style,
                wrap,
                lineSpacing,
                modifier,
                key,
                resolveTextInputAppearance(appearance, currentProfile),
            )
        }

        private fun resolveTextInputAppearance(
            appearance: TextInputAppearance,
            currentProfile: ProfileSnapshot,
        ): MinecraftTextInputAppearance =
            when (appearance) {
                TextInputAppearance.Default -> {
                    MinecraftTextInputAppearance(currentProfile.normalTextField, currentProfile.highlightedTextField)
                }

                is TextInputAppearance.Custom -> {
                    val normal = resolveImage(appearance.normal)
                    val focused = resolveImage(appearance.focused)
                    val disabled = resolveImage(appearance.disabled)
                    if (normal.hasCenter(appearance.border) && focused.hasCenter(appearance.border) && disabled.hasCenter(appearance.border)) {
                        MinecraftTextInputAppearance(
                            normal,
                            focused,
                            disabled,
                            appearance.border,
                            appearance.caretColor,
                            appearance.compositionUnderlineColor,
                            legacyAppendCaret = false,
                        )
                    } else {
                        MinecraftTextInputAppearance(currentProfile.normalTextField, currentProfile.highlightedTextField)
                    }
                }
            }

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
            val currentProfile = requireProfile()
            require(0 < width) { "Minecraft Tab width must be positive." }
            val normalText = requireTextRenderer().create(label, TextStyle.Normal)
            val inactiveText = requireTextRenderer().create(label, TextStyle.Inactive)
            return createMinecraftTabElement(
                normalSprite = currentProfile.normalButton,
                highlightedSprite = currentProfile.highlightedButton,
                disabledSprite = currentProfile.disabledButton,
                normalText = normalText,
                inactiveText = inactiveText,
                label = normalText.text,
                width = width,
                enabled = enabled,
                selected = selected,
                underlined = selected && indicator === TabSelectionIndicator.Underline,
                customIndicator = customIndicator,
                modifier = modifier,
                key = key,
            )
        }

        override fun scrollArea(
            state: ScrollState,
            content: Element,
            scrollRate: Int,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            require(0 < scrollRate) { "Minecraft Scroll rate must be positive." }
            return createMinecraftScrollElement(
                currentProfile.listBackground,
                currentProfile.listHeaderSeparator,
                currentProfile.listFooterSeparator,
                state,
                scrollRate,
                content,
                modifier,
                key,
            )
        }

        override fun scrollbar(
            state: ScrollState,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val currentProfile = requireProfile()
            return createMinecraftScrollbarElement(
                currentProfile.scrollbarBackground,
                currentProfile.scrollbarThumb,
                state,
                modifier,
                key,
            )
        }

        override fun image(
            source: ImageSource,
            sourceRegion: IntRect?,
            size: IntSize?,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element {
            val resolved = resolveImage(source)
            val region = sourceRegion ?: IntRect(0, 0, resolved.size.width, resolved.size.height)
            val destination = size ?: IntSize(region.width, region.height)
            return createMinecraftImageElement(resolved, region, destination, modifier, key)
        }

        override fun playerHead(
            source: PlayerSkinSource,
            size: Int,
            showHat: Boolean,
            loading: Element?,
            failure: Element?,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element =
            when (source) {
                is PlayerSkinSource.Pixels -> {
                    createMinecraftPlayerHeadElement(source.skin, size, showHat, modifier, key)
                }

                PlayerSkinSource.CurrentPlayer,
                is PlayerSkinSource.Name,
                is PlayerSkinSource.Uuid,
                -> {
                    createMinecraftAsyncPlayerHeadElement(
                        platform,
                        source,
                        size,
                        showHat,
                        loading,
                        failure,
                        modifier,
                        key,
                    )
                }
            }

        override fun imageBackground(
            modifier: Modifier,
            source: ImageSource,
            scale: ImageScale,
        ): Modifier {
            val image = resolveImage(source)
            return if (image.hasCenter(Insets.Zero)) modifier.then(createMinecraftImageBackgroundModifier(image, scale)) else modifier
        }

        override fun imageBackground(
            modifier: Modifier,
            source: ImageSource,
            border: Insets,
            centerMode: NineSliceCenterMode,
        ): Modifier {
            val image = resolveImage(source)
            return when {
                image.hasCenter(Insets.Zero).not() -> modifier
                image.hasCenter(border) -> modifier.then(createMinecraftNineSliceImageBackgroundModifier(image, border, centerMode))
                else -> modifier.then(createMinecraftImageBackgroundModifier(image, ImageScale.Stretch))
            }
        }

        private fun resolveImage(source: ImageSource): DrawImage =
            when (source) {
                is ImageSource.Pixels -> {
                    source.image
                }

                is ImageSource.Resource -> {
                    requireProfile()
                    platform?.let { requireResourceImages().resolve(source.id, it) } ?: unavailableImage
                }
            }

        private fun requireResourceImages(): ResourceImages {
            requireProfile()
            return checkNotNull(resourceImages) { "Minecraft UI context is closed." }
        }

        private fun requireTextRenderer(): MinecraftTextRenderer {
            requireProfile()
            return checkNotNull(textRenderer) { "Minecraft UI context is closed." }
        }

        fun close() {
            check(Thread.currentThread() === ownerThread) { "Minecraft UI context requires its creator thread." }
            profile = null
            platform = null
            textRenderer = null
            resourceImages = null
        }

        private fun requireProfile(): ProfileSnapshot {
            check(Thread.currentThread() === ownerThread) { "Minecraft UI context requires its creator thread." }
            return checkNotNull(profile) { "Minecraft UI context is closed." }
        }

        companion object {
            /**
             * Creates one private callback-lifetime context.
             *
             * @param profile complete immutable profile available during evaluation.
             * @param platform optional version services available only during evaluation.
             * @param textRenderer host text service available during evaluation.
             * @param resourceImages host-lifetime resource-image resolver shared by deferred evaluations.
             * @return an active context bound to the current thread.
             */
            @JvmSynthetic
            fun create(
                profile: ProfileSnapshot,
                platform: MinecraftUiPlatform?,
                textRenderer: MinecraftTextRenderer,
                resourceImages: ResourceImages,
            ): Context = Context(profile, platform, textRenderer, resourceImages)
        }
    }

    private class ResourceImages {
        private val ownerThread = Thread.currentThread()
        private val images = HashMap<ResourceId, DrawImage>()
        private var retainedImageBytes = 0L
        private var closed = false

        fun resolve(
            id: ResourceId,
            platform: MinecraftUiPlatform,
        ): DrawImage {
            checkOwner()
            check(closed.not()) { "Minecraft resource image resolution is closed." }
            images[id]?.let { return it }
            val resolved =
                try {
                    platform.image(id)
                } catch (_: IllegalArgumentException) {
                    return unavailableImage
                } catch (_: IOException) {
                    return unavailableImage
                }
            if (resolved.hasCenter(Insets.Zero).not()) return unavailableImage
            if (images.size < MAX_RESOURCE_IMAGE_IDS) {
                admittedByteCount(resolved)?.let { byteCount ->
                    images[id] = resolved
                    retainedImageBytes += byteCount
                }
            }
            return resolved
        }

        fun close() {
            checkOwner()
            if (closed) return
            closed = true
            images.clear()
            retainedImageBytes = 0L
        }

        private fun admittedByteCount(image: DrawImage): Long? {
            val width = image.size.width.toLong()
            val height = image.size.height.toLong()
            if (width == 0L || height == 0L) return 0L
            val remainingBytes = MAX_RESOURCE_IMAGE_BYTES - retainedImageBytes
            val remainingPixels = remainingBytes / RGBA8_BYTES_PER_PIXEL
            if (remainingPixels / width < height) return null
            return width * height * RGBA8_BYTES_PER_PIXEL
        }

        private fun checkOwner() {
            check(Thread.currentThread() === ownerThread) { "Minecraft resource image resolution requires its owner thread." }
        }

        private companion object {
            private const val MAX_RESOURCE_IMAGE_IDS = 512
            private const val MAX_RESOURCE_IMAGE_BYTES = 128L * 1024L * 1024L
            private const val RGBA8_BYTES_PER_PIXEL = 4L
        }
    }

    private class Evaluator private constructor(
        initialProfile: ProfileSnapshot,
        initialPlatform: MinecraftUiPlatform?,
        initialTextRenderer: MinecraftTextRenderer,
    ) : (UiScope.() -> Unit) -> Element {
        private val ownerThread = Thread.currentThread()
        private val resourceImages = ResourceImages()
        private var profile: ProfileSnapshot? = initialProfile
        private var platform: MinecraftUiPlatform? = initialPlatform
        private var textRenderer: MinecraftTextRenderer? = initialTextRenderer

        override fun invoke(content: UiScope.() -> Unit): Element {
            check(Thread.currentThread() === ownerThread) { "Minecraft content evaluation requires the host owner thread." }
            val currentProfile = checkNotNull(profile) { "Minecraft content resources were released." }
            val currentPlatform = platform
            val currentTextRenderer = checkNotNull(textRenderer) { "Minecraft content resources were released." }
            val context = Context.create(currentProfile, currentPlatform, currentTextRenderer, resourceImages)
            return try {
                ComponentRuntimeBridge.evaluate(context, content)
            } finally {
                context.close()
            }
        }

        fun release() {
            check(Thread.currentThread() === ownerThread) { "Minecraft content release requires the host owner thread." }
            profile = null
            platform = null
            textRenderer = null
        }

        fun releaseResources() {
            check(Thread.currentThread() === ownerThread) { "Minecraft content resource release requires the host owner thread." }
            resourceImages.close()
        }

        companion object {
            /**
             * Creates one private owner-thread evaluator.
             *
             * @param profile complete profile retained until terminal release.
             * @param platform optional version services borrowed until terminal release.
             * @return a reusable evaluator that never retains application content.
             */
            @JvmSynthetic
            fun create(
                profile: ProfileSnapshot,
                platform: MinecraftUiPlatform?,
                textRenderer: MinecraftTextRenderer,
            ): Evaluator = Evaluator(profile, platform, textRenderer)
        }
    }
}

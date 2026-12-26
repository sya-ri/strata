package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.render.PlatformDrawCommand
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Immutable DOM presentation detached from state, callbacks, and retained nodes.
 * The renderer owns its DOM counterpart only while this identity occurs in the current frame.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal data class WebPresentation(
    val identity: Int,
    val kind: Kind,
    val label: String,
    val enabled: Boolean,
    val style: TextStyle,
    val progress: Double? = null,
    val font: String? = null,
    val focused: Boolean = false,
    val lineHeight: Int? = null,
    val lineSpacing: Int = 0,
    val displayOnly: Boolean = false,
    val selected: Boolean? = null,
    val underlined: Boolean = false,
    val checked: Boolean? = null,
    val slider: Slider? = null,
) : PlatformDrawCommand {
    /**
     * Native text written to the DOM and compared during hydration.
     * Multiline layout has already inserted its breaks. HTML parsing drops literal NULs and normalizes carriage returns.
     */
    val displayLabel: String =
        (if (lineHeight == null) label.replace(singleLineBreak, " ") else label).replace('\u0000', '\uFFFD')

    private companion object {
        val singleLineBreak = Regex("[\n\r\u000B\u000C\u0085\u2028\u2029]")
    }

    override fun withoutInput(): PlatformDrawCommand = copy(displayOnly = true)

    override fun transformed(
        source: IntRect,
        destination: FloatRect,
    ): PlatformDrawCommand = WebScaledPresentation(this, source, destination)

    /**
     * Numeric accessibility bounds and the normalized visual position at paint time.
     */
    data class Slider(
        val minimum: Double,
        val maximum: Double,
        val value: Double,
        val fraction: Double,
    )

    /**
     * Native DOM kinds and their matching portable semantics.
     */
    enum class Kind(
        val tag: String,
        val role: SemanticsRole,
    ) {
        /**
         * Plain native inline text with portable text semantics.
         */
        Text("span", SemanticsRole.Text),

        /**
         * Native button appearance with portable button semantics.
         */
        Button("button", SemanticsRole.Button),

        /**
         * Caller-controlled selection with optional indicator content.
         */
        Tab("button", SemanticsRole.Tab),

        Checkbox("button", SemanticsRole.Checkbox),
        CycleButton("button", SemanticsRole.CycleButton),
        Slider("button", SemanticsRole.Slider),

        /**
         * Native progress without a value while loading.
         */
        Progress("progress", SemanticsRole.ProgressBar),
    }
}

/**
 * Serializes DOM numbers using ECMAScript formatting so both browser targets can adopt the same HTML.
 * Kotlin/Wasm can emit a trailing decimal or a different exponent for the same value.
 */
internal fun webNumber(value: Double): String = js("String(value)")

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.text.TranslationFallback
import dev.s7a.strata.text.UiText
import dev.s7a.strata.text.withFont

/**
 * Immutable logical Unicode text and original UTF-16 font provenance shared by line layout and glyph shaping.
 *
 * Construction uses the declared key or literal fallback when translations are unavailable, and a replacement character for opaque platform text.
 * Every scalar keeps its innermost font selection; slicing cannot split a surrogate pair or change that selection.
 * The value owns no renderer, profile, native resource, or historical text.
 *
 * @property text full semantic value, flattened for deeply nested compositions.
 * @property value flattened logical text before shaping or hard-break normalization.
 */
internal class MinecraftTextContent private constructor(
    @get:JvmSynthetic
    internal val text: UiText,
    @get:JvmSynthetic
    internal val value: String,
    private val fonts: List<ResourceId>,
    private val inheritedFont: ResourceId,
) {
    /**
     * Returns the original font at a UTF-16 scalar boundary, or the innermost effective wrapper font for an empty value.
     * A fully empty concatenation inherits the effective selection of its first logical part.
     *
     * @param offset valid character offset, with zero accepted for empty text.
     * @return immutable resource identifier; no resource lookup occurs.
     * @throws IllegalArgumentException when the offset is not a scalar boundary within the value.
     */
    @JvmSynthetic
    internal fun fontAt(offset: Int): ResourceId {
        require(offset == scalarBoundary(offset) && (offset < value.length || value.isEmpty())) {
            "A font offset must identify an original Unicode scalar."
        }
        return if (value.isEmpty()) inheritedFont else fonts[offset]
    }

    /**
     * Compares complete semantic text and effective original font provenance, including an empty value's inherited selection.
     *
     * @param other detached current content from a replacement description.
     * @return true when reusing measured presentation and semantics is safe.
     */
    @JvmSynthetic
    internal fun equivalentTo(other: MinecraftTextContent): Boolean = text == other.text && value == other.value && fonts == other.fonts && inheritedFont == other.inheritedFont

    /**
     * Clamps an offset to the preceding scalar boundary of this logical value.
     *
     * @param offset possibly out-of-range UTF-16 offset.
     * @return a valid insertion position from zero through the string length.
     */
    @JvmSynthetic
    internal fun scalarBoundary(offset: Int): Int {
        val bounded = offset.coerceIn(0, value.length)
        return if (bounded < value.length && 0 < bounded && value[bounded].isLowSurrogate()) bounded - 1 else bounded
    }

    /**
     * Copies one scalar-aligned logical range into a minimal font-preserving text composition.
     *
     * @param start inclusive original UTF-16 offset.
     * @param end exclusive original UTF-16 offset.
     * @return detached literal or font composition without a reference to the original full text.
     * @throws IllegalArgumentException when a bound is invalid or splits a scalar.
     */
    @JvmSynthetic
    internal fun slice(
        start: Int,
        end: Int,
    ): UiText {
        require(start == scalarBoundary(start) && end == scalarBoundary(end) && start <= end) {
            "Text slices require ordered Unicode scalar boundaries."
        }
        if (start == end) {
            val offset = if (start == value.length && value.isNotEmpty()) value.offsetByCodePoints(start, -1) else start
            return UiText.Literal("").withFont(fontAt(offset))
        }
        val parts = ArrayList<UiText>()
        var first = start
        while (first < end) {
            val font = fonts[first]
            var last = first + Character.charCount(value.codePointAt(first))
            while (last < end && fonts[last] == font) last += Character.charCount(value.codePointAt(last))
            val literal = UiText.Literal(value.substring(first, last))
            parts.add(if (font == MinecraftTextRenderer.defaultFont) literal else literal.withFont(font))
            first = last
        }
        return if (parts.size == 1) parts[0] else UiText.Concatenated(parts)
    }

    /**
     * Factories and mandatory Unicode line-break recognition used by all runtime text layouts.
     */
    companion object {
        /**
         * Flattens one value while retaining original scalar font provenance without recursive descent.
         *
         * @param text logical label supplied by the application.
         * @param font font inherited by literals without an inner wrapper.
         * @param multiline permits mandatory Unicode hard breaks when true.
         * @param translate optional host lookup for one translation leaf, invoked only during declaration.
         * @return detached immutable content without any font-resource ownership.
         * @throws IllegalArgumentException for legacy formatting or hard breaks in a single-line literal.
         */
        @JvmSynthetic
        internal fun create(
            text: UiText,
            font: ResourceId = MinecraftTextRenderer.defaultFont,
            multiline: Boolean = false,
            translate: ((UiText.Translated) -> String?)? = null,
        ): MinecraftTextContent {
            val value = StringBuilder()
            val fonts = ArrayList<ResourceId>()
            var first: ResourceId? = null
            var flatten = false
            val pending = ArrayDeque<Part>()
            pending.add(Part(text, font, 0))
            var remaining = 65_536
            while (pending.isNotEmpty()) {
                if (remaining == 0) return replacement(font)
                remaining--
                val part = pending.removeLast()
                if (64 < part.depth) flatten = true
                when (val next = part.text) {
                    is UiText.WithFont -> {
                        pending.add(Part(next.text, next.font, part.depth + 1))
                    }

                    is UiText.Concatenated -> {
                        if (remaining - pending.size < next.parts.size) return replacement(font)
                        next.parts.asReversed().forEach { pending.add(Part(it, part.font, part.depth + 1)) }
                    }

                    else -> {
                        if (first == null) first = part.font
                        val literal = displayValue(next, translate, multiline)
                        if (text !is UiText.Literal && 1_048_576 - value.length < literal.length) return replacement(font)
                        append(literal, part.font, multiline, value, fonts)
                    }
                }
            }
            val result = value.toString()
            return MinecraftTextContent(if (flatten) UiText.Literal(result) else text, result, fonts, first ?: font)
        }

        /**
         * Recognizes Unicode mandatory line breaks; callers consume CRLF as a single break.
         *
         * @param codePoint decoded Unicode scalar.
         * @return true for LF, VT, FF, CR, NEL, LS, or PS.
         */
        @JvmSynthetic
        internal fun isHardBreak(codePoint: Int): Boolean =
            when (codePoint) {
                0x0A, 0x0B, 0x0C, 0x0D, 0x85, 0x2028, 0x2029 -> true
                else -> false
            }

        private class Part(
            val text: UiText,
            val font: ResourceId,
            val depth: Int,
        )

        private fun replacement(font: ResourceId): MinecraftTextContent = MinecraftTextContent(UiText.Literal("\uFFFD"), "\uFFFD", listOf(font), font)

        private fun displayValue(
            text: UiText,
            translate: ((UiText.Translated) -> String?)?,
            multiline: Boolean,
        ): String =
            when (text) {
                is UiText.Literal -> {
                    text.value
                }

                is UiText.Translated -> {
                    val resolved =
                        translate?.invoke(text) ?: when (val fallback = text.fallback) {
                            TranslationFallback.UseKey -> text.key
                            is TranslationFallback.Literal -> fallback.value
                        }
                    if (multiline) resolved.replace('\u00A7', '\uFFFD') else singleLineTranslation(resolved)
                }

                is UiText.Platform -> {
                    "\uFFFD"
                }

                else -> {
                    error("Composite values must be visited before their leaves.")
                }
            }

        private fun singleLineTranslation(text: String): String =
            buildString(text.length) {
                for (character in text) {
                    when {
                        isHardBreak(character.code) -> append(' ')
                        character == '\u00A7' -> append('\uFFFD')
                        else -> append(character)
                    }
                }
            }

        private fun append(
            text: String,
            font: ResourceId,
            multiline: Boolean,
            value: StringBuilder,
            fonts: MutableList<ResourceId>,
        ) {
            var offset = 0
            while (offset < text.length) {
                val codePoint = text.codePointAt(offset)
                require(codePoint != 0xA7 && (multiline || isHardBreak(codePoint).not())) { "Legacy formatting and single-line hard breaks are unsupported." }
                val scalar = if (codePoint in 0xD800..0xDFFF) 0xFFFD else codePoint
                value.appendCodePoint(scalar)
                val count = Character.charCount(codePoint)
                repeat(count) { fonts.add(font) }
                offset += count
            }
        }
    }
}

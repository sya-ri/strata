package dev.s7a.strata.runtime.web

import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextOverflow
import dev.s7a.strata.text.TextWrap

/**
 * Wraps only the visible prefix of a display label with the browser's prepared font.
 * Word wrapping preserves whitespace and falls back to scalar boundaries.
 */
internal class WebTextLines(
    private val policy: TextLayout.Multiline,
    private val maximumWidth: Int,
    private val width: (String) -> Int,
) {
    /**
     * Returns at most [capacity] lines, including a partially visible final line.
     */
    fun visible(
        text: String,
        capacity: Int,
    ): List<String> {
        if (capacity == 0 || maximumWidth == 0) return emptyList()
        val lines = ArrayList<String>()
        var omitted = false
        paragraphs@ for (paragraph in text.splitToSequence(breaks)) {
            var start = 0
            do {
                if (lines.size == capacity) {
                    omitted = true
                    break@paragraphs
                }
                val end = lineEnd(paragraph, start)
                lines.add(paragraph.substring(start, end))
                start = end
            } while (start < paragraph.length)
        }
        if (policy.overflow == TextOverflow.Ellipsis && width("…") <= maximumWidth) ellipsize(lines, omitted)
        return lines
    }

    private fun ellipsize(
        lines: MutableList<String>,
        omitted: Boolean,
    ) {
        for (index in lines.indices) {
            val line = lines[index]
            if ((omitted && index == lines.lastIndex) || maximumWidth < width(line)) {
                lines[index] = line.substring(0, fittingEnd(line, 0, "…")) + "…"
            }
        }
    }

    private fun lineEnd(
        text: String,
        start: Int,
    ): Int {
        if (policy.wrap == TextWrap.None || start == text.length) return text.length
        val end = fittingEnd(text, start, "")
        if (end == start) return boundary(text, start + 1)
        if (end == text.length || policy.wrap == TextWrap.Character) return end
        for (index in end - 1 downTo start) {
            val character = text[index]
            if (character.isWhitespace() && character !in nonBreaking) return index + 1
        }
        return end
    }

    // Probe growing prefixes so long labels need neither a measurement per character nor a scan of the entire suffix per row.
    private fun fittingEnd(
        text: String,
        start: Int,
        suffix: String,
    ): Int {
        if (maximumWidth == Int.MAX_VALUE) return text.length

        fun fits(end: Int): Boolean = width(text.substring(start, end) + suffix) <= maximumWidth
        var lower = start
        var upper = boundary(text, start + minOf(16, text.length - start))
        while (fits(upper)) {
            if (upper == text.length) return upper
            lower = upper
            upper = boundary(text, upper + minOf(upper - start, text.length - upper))
        }
        while (1 < upper - lower) {
            val middle = boundary(text, lower + (upper - lower) / 2)
            if (middle == upper) break
            if (fits(middle)) lower = middle else upper = middle
        }
        return lower
    }

    private fun boundary(
        value: String,
        offset: Int,
    ): Int = if (offset in 1 until value.length && value[offset - 1].isHighSurrogate() && value[offset].isLowSurrogate()) offset + 1 else offset

    private companion object {
        val breaks = Regex("\r\n|[\n\r\u000B\u000C\u0085\u2028\u2029]")
        val nonBreaking = setOf('\u00A0', '\u2007', '\u202F')
    }
}

package dev.s7a.strata.runtime.web

import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextOverflow
import dev.s7a.strata.text.TextWrap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Checks scalar, whitespace, truncation and visible-prefix boundaries independently of browser font metrics.
 */
internal class WebTextLinesTest {
    @Test
    fun wordFallbackPreservesSeparatorsAndNeverSplitsASupplementaryCharacter() {
        val words = WebTextLines(TextLayout.Multiline(), 3, String::length)
        assertEquals(listOf("a ", "bc", "🙂x"), words.visible("a bc🙂x", 3))
        assertEquals(listOf("a\u3000", "bcd"), words.visible("a\u3000bcd", 2))
        for (space in listOf('\u00A0', '\u2007', '\u202F')) {
            assertEquals(listOf("a${space}b", "cd"), words.visible("a${space}bcd", 2))
        }
        val narrow = WebTextLines(TextLayout.Multiline(TextWrap.Character), 1, String::length)
        assertEquals(listOf("🙂", "X", "🙂"), narrow.visible("🙂X🙂", 3))
        assertEquals(listOf("", "X", ""), narrow.visible("\r\nX\u2028", 3))
    }

    @Test
    fun oneEllipsisCoversSimultaneousLineAndWidthOverflow() {
        val policy = TextLayout.Multiline(TextWrap.None, overflow = TextOverflow.Ellipsis)
        val lines = WebTextLines(policy, 4, String::length)
        assertEquals(listOf("ab…"), lines.visible("ab🙂c\nmore", 1))
        assertEquals(listOf("abc…", "end"), lines.visible("abcdef\nend", 2))
        assertTrue(lines.visible("no height", 0).isEmpty())
    }

    @Test
    fun aSmallViewportDoesNotMeasureTheEntireUnseenParagraph() {
        var longest = 0
        val lines =
            WebTextLines(TextLayout.Multiline(), 12) {
                longest = maxOf(longest, it.length)
                it.length
            }
        assertEquals(listOf("x".repeat(12)), lines.visible("x".repeat(200_000), 1))
        assertTrue(longest < 100)
    }
}

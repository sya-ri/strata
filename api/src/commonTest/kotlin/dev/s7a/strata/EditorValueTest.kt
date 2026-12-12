@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata

import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Covers validation and observer failure as independent outcomes of external document writes.
 */
internal class EditorValueTest {
    @Test
    fun unsupportedInputLeavesBothDocumentsAndLiveReadersUntouched() {
        val field = TextFieldState("A", 3)
        val area = TextAreaState("A", 3)
        val updates = mutableListOf<String>()
        field.observe { updates.add(it) }.use {
            area.observe { updates.add(it) }.use {
                // Isolated surrogate string constants can become question marks in the JS intermediate representation.
                val high = charArrayOf(0xD800.toChar()).concatToString()
                val low = charArrayOf(0xDC00.toChar()).concatToString()
                for (invalid in listOf("\u0000", "\u007F", "\u00A7", high, low, "ABCD", "AB\uD83D\uDE42")) {
                    assertFalse(field.trySetValue(invalid))
                    assertFalse(area.trySetValue(invalid))
                }
                assertFalse(field.trySetValue("A\nB"))
                assertTrue(field.trySetValue("A"))
                assertEquals("A", field.value)
                assertEquals("A", area.value)
                assertTrue(updates.isEmpty())
                assertTrue(area.trySetValue("A\r\nB"))
                assertTrue(area.trySetValue("A\nB"))
                assertTrue(field.trySetValue("A\uD83D\uDE42"))
                assertEquals(listOf("A\nB", "A\uD83D\uDE42"), updates)
            }
        }
    }

    @Test
    fun anObserverFailureIsNotMistakenForInvalidText() {
        val field = TextFieldState()
        val expected = IllegalArgumentException("observer")
        val updates = mutableListOf<String>()
        field.observe { throw expected }.use {
            field.observe { updates.add(it) }.use {
                assertSame(expected, assertFailsWith<IllegalArgumentException> { field.trySetValue("A") })
                assertEquals(listOf("A"), updates)
                assertEquals("A", field.value)
            }
        }
    }
}

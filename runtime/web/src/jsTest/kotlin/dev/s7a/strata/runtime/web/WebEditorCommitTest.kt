package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame

/**
 * Exercises the gap between provisional DOM edits and the canonical value accepted by each document.
 */
internal class WebEditorCommitTest {
    @Test
    fun filteringAnEntireChangeRestoresTheValueAndCaretEvenWithoutAStateChange() {
        val field = TextFieldState("AB")
        val area = TextAreaState("XY")
        val root = document.createElement("div") as HTMLElement
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        TextField(field)
                        TextArea(area, TextAreaViewport.Lines(120, 3))
                    }
                },
                root,
                IntSize(160, 90),
            )
        try {
            val input = root.querySelector("input") as HTMLInputElement
            val text = root.querySelector("textarea") as HTMLTextAreaElement
            input.value = "A\u00a7B"
            input.setSelectionRange(2, 2)
            input.dispatchEvent(Event("input", js("({bubbles: true})")))
            assertEquals("AB", field.value)
            assertEquals(field.value, input.value)
            assertEquals(1, input.selectionStart)
            text.value = intArrayOf(88, 0xd800, 89).map(Int::toChar).toCharArray().concatToString()
            text.setSelectionRange(2, 2)
            text.dispatchEvent(Event("input", js("({bubbles: true})")))
            assertEquals("XY", area.value)
            assertEquals(area.value, text.value)
            assertEquals(1, text.selectionStart)
        } finally {
            host.close()
        }
    }

    @Test
    fun disablingAMirrorDiscardsItsPendingCompositionAndIgnoresLateEvents() {
        val field = TextFieldState("initial")
        val enabled = mutableStateOf(true)
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(160, 90)
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        TextField(field, enabled = enabled.value)
                        TextField(field)
                    }
                },
                root,
                viewport,
            )
        try {
            val first = root.querySelector("input") as HTMLInputElement
            val mirror = root.querySelectorAll("input").item(1) as HTMLInputElement
            first.dispatchEvent(Event("compositionstart", js("({bubbles: true})")))
            first.value = "uncommitted"
            enabled.value = false
            field.value = "replacement"
            host.render(viewport)
            assertFalse(first.hasAttribute("data-strata-composing"))
            assertEquals("replacement", first.value)
            first.value = "stale"
            first.dispatchEvent(Event("compositionend", js("({bubbles: true})")))
            first.dispatchEvent(Event("input", js("({bubbles: true})")))
            assertEquals("replacement", field.value)
            assertEquals("replacement", mirror.value)
            assertEquals(field.value, first.value)
            enabled.value = true
            host.render(viewport)
            assertSame(first, root.querySelector("input"))
            first.value = "current"
            first.dispatchEvent(Event("input", js("({bubbles: true})")))
            assertEquals("current", mirror.value)
        } finally {
            host.close()
        }
    }

    @Test
    fun malformedBeforeInputSkipsIsolatedSurrogatesWithoutSwallowingTheNextScalar() {
        val malformed = intArrayOf(0xd800, 65, 0xdc00, 0xd83d, 0xde00, 0xd800).map(Int::toChar).toCharArray().concatToString()
        val events = committedWebText("", malformed)
        assertEquals(listOf(65, 0x1f600), events.map { it.codePoint })
    }
}

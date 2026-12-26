package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onPress
import dev.s7a.strata.modifier.onTextInput
import dev.s7a.strata.modifier.scaleToFit
import dev.s7a.strata.modifier.size
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiInputPolicy
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame

/**
 * Exercises native editing, composition retention and independent state release in a real browser.
 */
internal class WebEditorTest {
    @Test
    fun extremeLineSpacingAndLineCountsConstrainBeforeBuildingDomValues() {
        val root = document.createElement("div") as HTMLElement
        val area = TextAreaState("A\nB")
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        Text("A\nB", layout = TextLayout.Multiline(lineSpacing = Int.MAX_VALUE))
                        TextArea(area, TextAreaViewport.Lines(100, Int.MAX_VALUE), lineSpacing = Int.MAX_VALUE)
                    }
                },
                root,
                IntSize(120, 80),
            )
        val input = root.querySelector("textarea") as HTMLTextAreaElement
        assertEquals("A\nB", input.value)
        assertFalse(input.style.height.startsWith("-"))
        assertFalse(input.style.lineHeight.startsWith("-"))
        assertEquals("A", root.firstElementChild?.textContent)
        host.close()
    }

    @Test
    fun positionalEditorsRebindInEitherOrderAndShareOnlyTheValue() {
        val first = TextFieldState("first")
        val second = TextFieldState("second")
        val states = mutableStateOf(listOf(first, second))
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val viewport = IntSize(160, 60)
        val host =
            mountWeb(
                UiDefinition { Column { for (state in states.value) TextField(state, IntSize(160, 30)) } },
                root,
                viewport,
            )

        fun input(index: Int) = root.querySelectorAll("input").item(index) as HTMLInputElement
        try {
            val previous = input(0)
            previous.focus()
            previous.dispatchEvent(bubblingEvent("compositionstart"))
            previous.value = "uncommitted"
            states.value = listOf(second, first)
            host.render(viewport)
            assertEquals("second", input(0).value)
            assertFalse(previous.isConnected)
            previous.dispatchEvent(bubblingEvent("compositionend"))
            assertEquals("first", input(1).value)
            states.value = listOf(first)
            host.render(viewport)
            assertEquals("first", input(0).value)
            states.value = listOf(first, first)
            host.render(viewport)
            input(0).value = "shared"
            input(0).dispatchEvent(bubblingEvent("input"))
            host.render(viewport)
            assertEquals("shared", input(1).value)
            assertEquals("second", second.value)
        } finally {
            host.close()
            root.remove()
        }
        first.value = "detached"
    }

    @Test
    fun nativeFocusAndConsumedEditingDoNotActivateAncestorActions() {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val state = TextFieldState("retained")
        var pressed = 0
        val host =
            mountWeb(
                UiDefinition {
                    Stack(Modifier.onPress { pressed += 1 }) {
                        TextField(
                            state,
                            IntSize(180, 30),
                            modifier =
                                Modifier.onTextInput {
                                    if (it is TextInputEvent.Character) InputResult.Consumed else InputResult.Ignored
                                },
                        )
                    }
                },
                root,
                IntSize(200, 60),
            )
        try {
            val input = root.querySelector("input") as HTMLInputElement
            input.focus()
            window.dispatchEvent(Event("blur"))
            window.dispatchEvent(Event("focus"))
            assertEquals(0, pressed)
            val before = beforeInput()
            assertFalse(input.dispatchEvent(before))
            assertEquals("retained", state.value)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun replacingAnEarlierSiblingDoesNotReinsertTheComposingEditor() {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val shown = mutableStateOf(true)
        val state = TextFieldState("original")
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        if (shown.value) Text("Before") else Spacer(Modifier.size(2, 24))
                        TextField(state, IntSize(160, 30), key = ElementKey("retained"))
                    }
                },
                root,
                IntSize(200, 100),
            )
        try {
            val input = root.querySelector("input") as HTMLInputElement
            input.focus()
            var blurred = 0
            input.addEventListener("blur", { blurred += 1 })
            input.dispatchEvent(bubblingEvent("compositionstart"))
            input.value = "変換中"
            shown.value = false
            host.render(IntSize(200, 100))
            assertEquals(0, blurred)
            assertSame(input, root.querySelector("input"))
            assertSame(input, document.activeElement)
            assertEquals("変換中", input.value)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun scaledNativeEditorsKeepIdentityFocusAndSelectionDuringResize() {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val state = TextFieldState("scaled")
        val title = mutableStateOf("Scaled")
        val host =
            mountWeb(
                UiDefinition {
                    Column(Modifier.scaleToFit(IntSize(100, 80), allowUpscaling = true)) {
                        Text(title.value)
                        TextField(state, IntSize(100, 20), key = ElementKey("scaled-editor"))
                    }
                },
                root,
                IntSize(200, 160),
            )
        try {
            val input = root.querySelector("input") as HTMLInputElement
            input.focus()
            input.setSelectionRange(1, 3)
            assertEquals(200.0, input.getBoundingClientRect().width)
            host.render(IntSize(200, 160))
            assertFalse(
                input.changesInlineStyle {
                    title.value = "Edited"
                    host.render(IntSize(200, 160))
                },
            )
            val changes =
                input.countAttributeChanges {
                    title.value = "Scaled"
                    host.render(IntSize(200, 160))
                }
            assertEquals(0, changes)
            host.render(IntSize(300, 240))
            assertSame(input, root.querySelector("input"))
            assertSame(input, document.activeElement)
            assertEquals(1, input.selectionStart)
            assertEquals(3, input.selectionEnd)
            assertEquals(300.0, input.getBoundingClientRect().width)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun retainedEditorKeepsSelectionCompositionAndFocusAcrossUpdatesAndResize() {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val field = TextFieldState("initial", 100)
        val revision = mutableStateOf(0)
        val host =
            mountWeb(
                UiDefinition(inputPolicy = UiInputPolicy.Movement) {
                    Column {
                        Text("Revision ${revision.value}")
                        TextField(field, IntSize(160, 30), key = ElementKey("editor"))
                    }
                },
                root,
                IntSize(200, 100),
            )
        try {
            val input = root.querySelector("input") as HTMLInputElement
            input.focus()
            input.value = "日本語"
            input.dispatchEvent(bubblingEvent("input"))
            assertEquals("日本語", field.value)
            input.setSelectionRange(1, 2)
            input.dispatchEvent(bubblingEvent("compositionstart"))
            input.value = "日ほん語"
            revision.value += 1
            host.render(IntSize(240, 120))
            assertSame(input, root.querySelector("input"))
            assertSame(input, document.activeElement)
            assertEquals("日ほん語", input.value)
            assertEquals("日本語", field.value)
            input.value = "日本語"
            input.dispatchEvent(bubblingEvent("compositionend"))
            assertEquals("日本語", field.value)
            input.setSelectionRange(1, 2)
            revision.value += 1
            host.render(IntSize(260, 120))
            assertEquals(1, input.selectionStart)
            assertEquals(2, input.selectionEnd)
        } finally {
            host.close()
            assertFalse(root.hasChildNodes())
            root.remove()
        }
        val next = mountWeb(UiDefinition { TextField(field, IntSize(160, 30)) }, root, IntSize(200, 100))
        next.close()
    }

    @Test
    fun externalReplacementsRetainBackwardSelectionsAndClampTheirEndpoints() {
        val field = TextFieldState("first")
        val area = TextAreaState("first")
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val viewport = IntSize(200, 120)
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        TextField(field)
                        TextArea(area, TextAreaViewport.Lines(160, 3))
                    }
                },
                root,
                viewport,
            )
        try {
            val input = root.querySelector("input") as HTMLInputElement
            val text = root.querySelector("textarea") as HTMLTextAreaElement
            input.focus()
            input.setSelectionRange(1, 4, "backward")
            field.value = "other"
            host.render(viewport)
            assertSame(input, document.activeElement)
            assertEquals(field.value, input.defaultValue)
            assertEquals(1, input.selectionStart)
            assertEquals(4, input.selectionEnd)
            assertEquals("backward", input.selectionDirection)

            input.value = "edited"
            input.dispatchEvent(bubblingEvent("input"))
            input.setSelectionRange(1, 5, "backward")
            field.value = "new"
            host.render(viewport)
            assertEquals(field.value, input.value)
            assertEquals(1, input.selectionStart)
            assertEquals(3, input.selectionEnd)
            assertEquals("backward", input.selectionDirection)

            text.focus()
            text.setSelectionRange(1, 4, "backward")
            area.value = "a\nb"
            host.render(viewport)
            assertSame(text, document.activeElement)
            assertEquals(area.value, text.defaultValue)
            assertEquals(area.value, text.value)
            assertEquals(1, text.selectionStart)
            assertEquals(3, text.selectionEnd)
            assertEquals("backward", text.selectionDirection)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun nativeMultilineInputNormalizesPasteAndKeepsDomThroughExternalValueUpdates() {
        val root = document.createElement("div") as HTMLElement
        val area = TextAreaState(maxLength = 100)
        val host = mountWeb(UiDefinition { TextArea(area, TextAreaViewport.Size(IntSize(200, 80))) }, root, IntSize(220, 100))
        try {
            val input = root.querySelector("textarea") as HTMLTextAreaElement
            assertEquals("textbox", input.getAttribute("role"))
            assertEquals("true", input.getAttribute("aria-multiline"))
            assertEquals(1, root.querySelectorAll("[role='textbox']").length)
            input.value = "日本語\nsecond line"
            input.dispatchEvent(bubblingEvent("input"))
            assertEquals("日本語\nsecond line", area.value)
            area.value = "server update\n日本語"
            host.render(IntSize(220, 100))
            assertSame(input, root.querySelector("textarea"))
            assertEquals(area.value, input.value)
        } finally {
            host.close()
        }
    }
}

private fun beforeInput(): Event = js("new InputEvent('beforeinput', {data:'x', inputType:'insertText', bubbles:true, cancelable:true})")

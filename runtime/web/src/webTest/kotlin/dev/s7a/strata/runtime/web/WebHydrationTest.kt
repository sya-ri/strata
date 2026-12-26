@file:Suppress("DEPRECATION") // Compatibility overloads and regression coverage retain the deprecated screen entry points.

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiPresentation
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.parsing.DOMParser
import kotlin.js.toJsString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Verifies that serialized initial HTML is reused only when an independent screen factory reproduces its initial content.
 */
internal class WebHydrationTest {
    private val viewport = IntSize(320, 100)

    @Test
    fun singleLineDisplaySurvivesHtmlParsingWithOriginalSemanticText() {
        val root = document.createElement("div") as HTMLElement
        val label = "A\r\nB\u2028C\u0000D"

        fun screen() = UiDefinition { Text(label) }
        root.innerHTML = renderWebHtml(screen(), viewport)
        val initial = checkNotNull(root.firstElementChild)
        assertEquals("A  B C\uFFFDD", initial.textContent)
        val host = mountWeb(screen(), root, viewport)
        try {
            assertSame(initial, root.firstElementChild)
            assertEquals(label, initial.getAttribute("aria-label"))
        } finally {
            host.close()
        }
    }

    @Test
    fun leadingLineBreaksSurviveFragmentAndDocumentParsing() {
        for (value in listOf("\n", "\n\nA<&>\nB", "A\nB")) {
            fun definition() = UiDefinition { TextArea(TextAreaState(value), TextAreaViewport.Lines(160, 4)) }
            val fragment = document.createElement("div") as HTMLElement
            fragment.innerHTML = renderWebHtml(definition(), viewport)
            val page = renderWebDocument(definition(), viewport, "Example", "app.js")
            val root = DOMParser().parseFromString(page, "text/html".toJsString()).getElementById("strata-root") as HTMLElement
            for (target in listOf(fragment, root)) {
                val input = target.querySelector("textarea") as HTMLTextAreaElement
                assertEquals(value, input.value)
                assertEquals(value, input.defaultValue)
                mountWeb(definition(), target, viewport).use {
                    assertSame(input, target.querySelector("textarea"))
                }
            }
        }
    }

    @Test
    fun editorConfigurationMustMatchBeforeOwnershipTransfers() {
        fun editor(
            enabled: Boolean,
            limit: Int,
        ) = UiDefinition { TextField(TextFieldState("initial", limit), enabled = enabled) }
        val root = document.createElement("div") as HTMLElement
        root.innerHTML = renderWebHtml(editor(false, 16), viewport)
        val original = root.outerHTML
        val input = root.querySelector("input") as HTMLInputElement
        assertNull(mountWebOrNull(editor(true, 16), root, viewport))
        assertNull(mountWebOrNull(editor(false, 20), root, viewport))
        assertEquals(original, root.outerHTML)
        assertSame(input, root.querySelector("input"))
        mountWeb(editor(false, 16), root, viewport).use {
            assertSame(input, root.querySelector("input"))
        }
    }

    @Test
    fun serializedHtmlKeepsNativeIdentityWhenConnectedToFreshState() {
        val root = document.createElement("div") as HTMLElement
        root.innerHTML = initialHtml()
        val initial = checkNotNull(root.firstElementChild)
        val label = mutableStateOf("Initial")
        val host = mountWeb(ScreenDefinition("Hydrate") { Stack { Text(label.value) } }, root, viewport)
        try {
            assertSame(initial, root.firstElementChild)
            label.value = "Connected"
            host.render(viewport)
            assertSame(initial, root.firstElementChild)
            assertEquals("Connected", initial.textContent)
        } finally {
            host.close()
        }
    }

    @Test
    fun optionalMountRejectsMarkupAndThemeMismatchesBeforeAdoptionAndCanRetry() {
        val root = document.createElement("div") as HTMLElement
        root.innerHTML = initialHtml()
        val first = root.firstChild
        val html = root.outerHTML
        assertNull(mountWebOrNull(UiDefinition { Stack { Text("Other") } }, root, viewport))
        assertEquals(html, root.outerHTML)
        assertSame(first, root.firstChild)
        root.setAttribute("data-strata-theme-root", "unavailable")
        assertNull(mountWebOrNull(UiDefinition { Stack { Text("Initial") } }, root, viewport))
        assertSame(first, root.firstChild)
        assertEquals("unavailable", root.getAttribute("data-strata-theme-root"))
        root.removeAttribute("data-strata-theme-root")
        val host = checkNotNull(mountWebOrNull(UiDefinition { Stack { Text("Initial") } }, root, viewport))
        assertSame(first, root.firstChild)
        host.close()
        assertNull(root.firstChild)
    }

    @Test
    fun optionalMountLeavesUserEditedInputAndUnsupportedHudUntouched() {
        val root = document.createElement("div") as HTMLElement

        fun editor(): UiDefinition = UiDefinition { TextField(TextFieldState("initial")) }
        root.innerHTML = renderWebHtml(editor(), viewport)
        val input = root.querySelector("input") as HTMLInputElement
        input.value = "in progress"
        assertNull(mountWebOrNull(editor(), root, viewport))
        assertEquals("in progress", input.value)
        val hud = UiDefinition(presentation = UiPresentation.Hud) { error("HUD evaluated") }
        hud.use { assertNull(mountWebOrNull(it, root, viewport)) }
        assertSame(input, root.querySelector("input"))
        val failure = IllegalStateException("application failure")
        assertSame(failure, assertFailsWith<IllegalStateException> { mountWebOrNull(UiDefinition { throw failure }, root, viewport) })
        assertSame(input, root.querySelector("input"))
    }

    @Test
    fun mismatchedInitialContentLeavesTheStaticHtmlIntact() {
        val root = document.createElement("div") as HTMLElement
        val html = initialHtml()
        root.innerHTML = html
        assertFailsWith<IllegalStateException> {
            mountWeb(ScreenDefinition("Mismatch") { Stack { Text("Different") } }, root, viewport)
        }
        assertEquals(html, root.innerHTML)
    }

    @Test
    fun matchingTextInsideUnexpectedMarkupIsRejectedWithoutMutation() {
        val root = document.createElement("div") as HTMLElement
        root.innerHTML = initialHtml()
        checkNotNull(root.firstElementChild).innerHTML = "<strong>Initial</strong>"
        val html = root.innerHTML
        assertFailsWith<IllegalStateException> {
            mountWeb(ScreenDefinition("Nested") { Stack { Text("Initial") } }, root, viewport)
        }
        assertEquals(html, root.innerHTML)
    }

    @Test
    fun formattingWhitespaceIsRemovedAfterSuccessfulValidation() {
        val root = document.createElement("div") as HTMLElement
        root.innerHTML = "\n  ${initialHtml()}\n"
        val initial = checkNotNull(root.firstElementChild)
        val host = mountWeb(ScreenDefinition("Whitespace") { Stack { Text("Initial") } }, root, viewport)
        try {
            assertEquals(1, root.childNodes.length)
            assertSame(initial, root.firstChild)
        } finally {
            host.close()
        }
    }

    private fun initialHtml(): String = renderWebHtml(ScreenDefinition("Build") { Stack { Text("Initial") } }, viewport)
}

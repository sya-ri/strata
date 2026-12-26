package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Row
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
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.semantics
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.PlatformText
import dev.s7a.strata.text.UiText
import dev.s7a.strata.text.UiTextArgument
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.KeyboardEventInit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Exercises public modifier composition through native accessibility, focus and paint order.
 */
internal class WebSemanticsTest {
    @Test
    fun visualAndAccessibleTextUseTheSamePreparedResolverOnEveryUpdate() {
        val root = document.createElement("div") as HTMLElement
        val count = mutableStateOf(3)
        val viewport = IntSize(140, 50)
        val resources =
            WebUiResources().withTextResolver { text ->
                when (text) {
                    is UiText.Translated -> "Count " + (text.arguments.single() as UiTextArgument.IntValue).value
                    is UiText.Platform -> "Ready"
                    else -> null
                }
            }
        val host =
            mountWeb(
                UiDefinition {
                    val label = UiText.Translated("test.items", listOf(UiTextArgument.IntValue(count.value)))
                    val value = UiText.Concatenated(UiText.Literal("Status "), UiText.Platform(Payload))
                    Text(label, modifier = Modifier.semantics(Semantics(label, SemanticsRole.Text, value)))
                },
                root,
                viewport,
                resources,
            )
        try {
            val node = checkNotNull(root.querySelector("[aria-label]"))
            assertEquals("Count 3", node.textContent)
            assertEquals("Count 3", node.getAttribute("aria-label"))
            assertEquals("Status Ready", node.getAttribute("aria-valuetext"))
            count.value = 9
            host.render(viewport)
            assertSame(node, root.querySelector("[aria-label]"))
            assertEquals("Count 9", node.textContent)
            assertEquals(node.textContent, node.getAttribute("aria-label"))
        } finally {
            host.close()
        }
    }

    @Test
    fun preparedMarkupAndLivePresentationShareResolutionAndNativeIdentity() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(120, 30)
        val label = UiText.Translated("test.label")
        val resources = WebUiResources().withTextResolver { "<resolved>" }

        fun screen(): UiDefinition = UiDefinition { Text(label, modifier = Modifier.semantics(Semantics(label))) }
        root.innerHTML = renderWebHtml(screen(), viewport, resources)
        val initial = checkNotNull(root.querySelector("[aria-label]"))
        assertEquals("<resolved>", initial.getAttribute("aria-label"))
        assertEquals("<resolved>", initial.textContent)
        val html = renderWebDocument(screen(), viewport, "Example", "application.js", resources)
        assertTrue(html.contains("&lt;resolved&gt;"))
        mountWeb(screen(), root, viewport, resources).use { assertSame(initial, root.querySelector("[aria-label]")) }
    }

    @Test
    fun unavailableTextAndFontUseDeclaredFallbacksWithoutRecursiveTraversal() {
        val root = document.createElement("div") as HTMLElement
        val arguments = listOf(UiTextArgument.IntValue(2))
        val font = ResourceId("test", "missing")
        val value = UiText.Translated("test.items", arguments)
        var label: UiText = UiText.Translated("test.items", arguments, "Items")
        repeat(4_096) { label = UiText.WithFont(label, font) }
        val host =
            mountWeb(
                UiDefinition {
                    Text(label, modifier = Modifier.semantics(Semantics(label, SemanticsRole.Text, value)))
                },
                root,
                IntSize(120, 30),
                WebUiResources().withTextResolver { null },
            )
        try {
            val node = checkNotNull(root.querySelector("[aria-label]"))
            assertEquals("Items", node.textContent)
            assertEquals("Items", node.getAttribute("aria-label"))
            assertEquals("test.items", node.getAttribute("aria-valuetext"))
            assertEquals("\uFFFD", WebUiResources().resolveText(UiText.Platform(Payload)))
        } finally {
            host.close()
        }
    }

    private object Payload : PlatformText

    @Test
    fun pendingFrameCannotRestoreThePreviousOwnerDuringNativeEditorFocus() {
        val root = document.createElement("div") as HTMLElement
        document.body?.appendChild(root)
        val revision = mutableStateOf(0)
        val state = TextAreaState()
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        Text("Revision ${revision.value}")
                        Stack(Modifier.size(100, 24).semantics(Semantics(UiText.Literal("Action"), SemanticsRole.Button)).onActivate {}) { Text("Action") }
                        TextArea(state, TextAreaViewport.Size(IntSize(100, 30)))
                    }
                },
                root,
                IntSize(120, 120),
            )
        try {
            val button = root.querySelector("button") as HTMLButtonElement
            val editor = root.querySelector("textarea") as HTMLTextAreaElement
            button.focus()
            assertSame(button, document.activeElement)
            revision.value += 1
            editor.focus()
            assertSame(editor, document.activeElement)
            editor.value = "日本語の下書き"
            editor.dispatchEvent(bubblingEvent("input"))
            editor.setSelectionRange(1, 3)
            revision.value += 1
            host.render(IntSize(120, 120))
            assertEquals("日本語の下書き", state.value)
            assertEquals(state.value, editor.value)
            assertSame(editor, document.activeElement)
            assertEquals(1, editor.selectionStart)
            assertEquals(3, editor.selectionEnd)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun aHandledSpacePressOwnsItsReleaseWithoutBlockingEditorsOrAccessibilityClicks() {
        val root = document.createElement("div") as HTMLElement
        document.body?.appendChild(root)
        val state = TextFieldState()
        var actions = 0
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        Stack(Modifier.size(80, 24).semantics(Semantics(UiText.Literal("Action"), SemanticsRole.Button)).onActivate { actions += 1 }) { Text("Action") }
                        TextField(state, IntSize(90, 24))
                    }
                },
                root,
                IntSize(120, 100),
            )

        fun space(type: String) = KeyboardEvent(type, KeyboardEventInit(code = "Space", bubbles = true, cancelable = true))

        try {
            val button = root.querySelector("button") as HTMLButtonElement
            val editor = root.querySelector("input") as HTMLElement
            button.focus()
            assertFalse(button.dispatchEvent(space("keydown")))
            assertFalse(button.dispatchEvent(space("keydown")))
            assertEquals(2, actions)
            assertFalse(button.dispatchEvent(space("keyup")))
            assertTrue(button.dispatchEvent(space("keyup")))
            button.click()
            assertEquals(3, actions)
            assertFalse(button.dispatchEvent(space("keydown")))
            window.dispatchEvent(Event("blur"))
            assertTrue(button.dispatchEvent(space("keyup")))
            editor.focus()
            assertTrue(editor.dispatchEvent(space("keydown")))
            assertTrue(editor.dispatchEvent(space("keyup")))
            assertEquals(4, actions)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun composedActionsExposeNamesAndRetainNativeFocusThroughKeyedReorder() {
        val root = document.createElement("div") as HTMLElement
        document.body?.appendChild(root)
        val reverse = mutableStateOf(false)
        val disabled = mutableStateOf(false)
        val revision = mutableStateOf(0)
        var actions = 0
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        Text("Revision ${revision.value}")
                        for (id in if (reverse.value) listOf("Second", "First") else listOf("First", "Second")) {
                            Stack(Modifier.size(80, 24).semantics(Semantics(UiText.Literal(id), SemanticsRole.Button, disabled = disabled.value)).onActivate(enabled = disabled.value.not()) { actions += 1 }, key = ElementKey(id)) {
                                Text(id)
                            }
                        }
                    }
                },
                root,
                IntSize(120, 100),
            )
        try {
            val first = root.querySelector("button[aria-label='First']") as HTMLButtonElement
            assertEquals(0, first.tabIndex)
            first.focus()
            assertSame(first, document.activeElement)
            var focusLosses = 0
            first.addEventListener("focusout", { _: Event -> focusLosses += 1 })
            revision.value += 1
            host.render(IntSize(120, 100))
            assertEquals(0, focusLosses)
            assertSame(first, document.activeElement)
            assertEquals("none", window.getComputedStyle(first).getPropertyValue("outline-style"))
            first.click()
            assertEquals(1, actions)
            first.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(code = "Tab", bubbles = true, cancelable = true)))
            val second = root.querySelector("button[aria-label='Second']") as HTMLButtonElement
            assertSame(second, document.activeElement)
            second.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(code = "Enter", bubbles = true, cancelable = true)))
            second.dispatchEvent(KeyboardEvent("keyup", KeyboardEventInit(code = "Enter", bubbles = true, cancelable = true)))
            assertEquals(2, actions)
            reverse.value = true
            host.render(IntSize(160, 100))
            assertSame(second, root.querySelector("button[aria-label='Second']"))
            assertSame(second, document.activeElement)
            disabled.value = true
            host.render(IntSize(160, 100))
            assertEquals(-1, first.tabIndex)
            assertEquals("true", first.getAttribute("aria-disabled"))
            first.click()
            assertEquals(2, actions)
        } finally {
            host.close()
            assertFalse(root.hasChildNodes())
            root.remove()
        }
    }

    @Test
    fun interleavedProxiesAndDecorationsLeaveNativeNamesOnTheMatchingText() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(240, 600)
        val prefix = mutableStateOf("First")
        val screen =
            UiDefinition {
                Column {
                    repeat(12) { index ->
                        Spacer(Modifier.size(8, 8).semantics(Semantics(UiText.Literal("Proxy $index"), SemanticsRole.Button)))
                        Text("${prefix.value} $index", modifier = Modifier.background(ArgbColor(-1)))
                    }
                }
            }
        mountWeb(screen, root, viewport).use { host ->
            val labels = List(12) { index -> checkNotNull(root.children.item(index * 3 + 2)) }
            val firstProxy = root.firstElementChild as HTMLButtonElement
            assertFalse(
                firstProxy.changesInlineStyle {
                    prefix.value = "Next"
                    host.render(viewport)
                },
            )
            assertSame(firstProxy, root.firstElementChild)
            assertEquals(36, root.childElementCount)
            labels.forEachIndexed { index, label ->
                val proxy = root.children.item(index * 3) as HTMLButtonElement
                assertEquals("Proxy $index", proxy.getAttribute("aria-label"))
                assertFalse(checkNotNull(root.children.item(index * 3 + 1)).hasAttribute("aria-label"))
                assertSame(label, root.children.item(index * 3 + 2))
                assertEquals("Next $index", label.textContent)
                assertEquals(label.textContent, label.getAttribute("aria-label"))
            }
        }
    }

    @Test
    fun anUnpaintedButtonAndItsNativeNeighborKeepIndependentNamesAndActions() {
        val root = document.createElement("div") as HTMLElement
        val pressed = mutableListOf<String>()
        val screen =
            UiDefinition {
                Row(spacing = 8) {
                    Spacer(
                        Modifier
                            .size(20, 20)
                            .semantics(Semantics(UiText.Literal("First"), SemanticsRole.Button))
                            .onActivate { pressed.add("first") },
                    )
                    Button("Second", width = 60, modifier = Modifier.onActivate { pressed.add("second") })
                }
            }
        mountWeb(screen, root, IntSize(88, 20)).use {
            val first = checkNotNull(root.querySelector("[aria-label='First']") as? HTMLButtonElement)
            val second = checkNotNull(root.querySelector("[aria-label='Second']") as? HTMLButtonElement)
            assertEquals("0px", first.style.left)
            assertEquals("28px", second.style.left)
            first.click()
            second.click()
            assertEquals(listOf("first", "second"), pressed)
        }
    }

    @Test
    fun semanticSurfacesRespectNativeEditorPaintOrder() {
        val root = document.createElement("div") as HTMLElement
        document.body?.appendChild(root)
        val reverse = mutableStateOf(false)
        val state = TextFieldState()
        val host =
            mountWeb(
                UiDefinition {
                    Stack {
                        if (reverse.value) TextField(state, IntSize(100, 30), key = ElementKey("editor"))
                        Stack(Modifier.size(100, 30).semantics(Semantics(UiText.Literal("Surface"), SemanticsRole.Button)).onActivate {}, key = ElementKey("action")) { Text("Surface") }
                        if (reverse.value.not()) TextField(state, IntSize(100, 30), key = ElementKey("editor"))
                    }
                },
                root,
                IntSize(120, 80),
            )
        try {
            val bounds = root.getBoundingClientRect()
            assertSame(root.querySelector("input"), document.elementFromPoint(bounds.left + 10, bounds.top + 10))
            reverse.value = true
            host.render(IntSize(120, 80))
            assertSame(root.querySelector("button"), document.elementFromPoint(bounds.left + 10, bounds.top + 10))
        } finally {
            host.close()
            root.remove()
        }
    }
}

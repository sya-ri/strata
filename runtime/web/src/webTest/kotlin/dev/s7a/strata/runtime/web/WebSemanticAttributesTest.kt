package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.runtime.semantics.SemanticsEntry
import dev.s7a.strata.runtime.semantics.SemanticsOwner
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Checks the actual DOM writes and removal of stale accessibility state on retained elements.
 */
internal class WebSemanticAttributesTest {
    private val bounds = IntRect(0, 0, 40, 20)
    private val owner = SemanticsOwner(7, true, false, 0, 0, bounds)
    private val resources = WebUiResources()

    @Test
    fun updatingOneLabelLeavesOtherNativeAttributesUntouched() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(200, 80)
        val label = mutableStateOf("First")
        val screen =
            UiDefinition {
                Column {
                    Text(label.value)
                    Text("Stable")
                }
            }
        mountWeb(screen, root, viewport).use { host ->
            val first = root.firstElementChild as HTMLElement
            val stable = root.lastElementChild as HTMLElement
            val changes =
                root.countAttributeChanges {
                    label.value = "Next"
                    host.render(viewport)
                }
            assertSame(first, root.firstElementChild)
            assertSame(stable, root.lastElementChild)
            assertEquals("Next", first.getAttribute("aria-label"))
            assertEquals(1, changes)
        }
    }

    @Test
    fun stableDisabledButtonsKeepNativeStateUntilTheyAreEnabled() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(200, 80)
        val enabled = mutableStateOf(false)
        val label = mutableStateOf("First")
        val screen =
            UiDefinition {
                Column {
                    Text(label.value)
                    Button("Submit", width = 80, enabled = enabled.value, modifier = Modifier.onActivate {})
                }
            }
        mountWeb(screen, root, viewport).use { host ->
            val button = root.lastElementChild as HTMLButtonElement
            assertTrue(button.disabled)
            label.value = "Next"
            assertEquals(0, button.countAttributeChanges { host.render(viewport) })
            enabled.value = true
            host.render(viewport)
            assertSame(button, root.lastElementChild)
            assertFalse(button.disabled)
            assertEquals("false", button.getAttribute("aria-disabled"))
        }
    }

    @Test
    fun changingRolesOrRemovingSemanticsClearsOnlyOwnedAttributes() {
        val element = document.createElement("span") as HTMLElement
        element.setAttribute("data-extra", "keep")
        val initial = Semantics(UiText.Literal("Toggle"), SemanticsRole.Button, UiText.Literal("Yes"), disabled = true, selected = true, checked = true)
        val hidden = owner.copy(visibleBounds = IntRect(0, 0, 0, 0))
        WebSemanticsDom.update(element, SemanticsEntry(bounds, initial, hidden), false, resources)
        assertEquals("true", element.getAttribute("aria-pressed"))
        assertEquals("true", element.getAttribute("aria-hidden"))
        assertEquals("true", element.getAttribute("aria-checked"))
        assertEquals(-1, element.tabIndex)

        val tab = Semantics(role = SemanticsRole.Tab, selected = false)
        WebSemanticsDom.update(element, SemanticsEntry(bounds, tab, owner), false, resources)
        assertEquals("tab", element.getAttribute("role"))
        assertEquals("false", element.getAttribute("aria-selected"))
        assertEquals("false", element.getAttribute("aria-disabled"))
        assertEquals(0, element.tabIndex)
        for (attribute in listOf("aria-pressed", "aria-label", "aria-valuetext", "aria-checked", "aria-hidden")) {
            assertNull(element.getAttribute(attribute), attribute)
        }

        val area = Semantics(role = SemanticsRole.TextArea)
        WebSemanticsDom.update(element, SemanticsEntry(bounds, area, owner), false, resources)
        assertEquals("true", element.getAttribute("aria-multiline"))
        assertFalse(element.hasAttribute("aria-selected"))
        WebSemanticsDom.update(element, null, false, resources)
        assertEquals(1, element.attributes.length)
        assertEquals("keep", element.getAttribute("data-extra"))
    }
}

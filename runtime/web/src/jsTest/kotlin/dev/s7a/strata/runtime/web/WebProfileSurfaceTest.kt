package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.LoadingIndicator
import dev.s7a.strata.component.ProgressBar
import dev.s7a.strata.component.Slot
import dev.s7a.strata.component.Slots
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.containerBackground
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.ComponentRuntimeBridge
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLProgressElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Browser presentations for profile declarations without a game resource pack or inventory.
 */
internal class WebProfileSurfaceTest {
    @Test
    fun indeterminateProgressHydratesWithoutAnInventedValue() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(30, 9)
        val loading = mutableStateOf(true)

        fun screen() =
            UiDefinition {
                if (loading.value) LoadingIndicator() else ProgressBar(0.0)
            }
        root.innerHTML = renderWebHtml(screen(), viewport)
        val progress = root.firstElementChild as HTMLProgressElement
        assertFalse(progress.hasAttribute("value"))
        assertFalse(progress.hasAttribute("aria-valuetext"))
        mountWeb(screen(), root, viewport).use { host ->
            assertSame(progress, root.firstElementChild)
            loading.value = false
            host.render(viewport)
            assertSame(progress, root.firstElementChild)
            assertTrue(progress.hasAttribute("value"))
            assertEquals("0%", progress.getAttribute("aria-valuetext"))
            val snapshot = root.cloneNode(true) as HTMLElement
            assertNull(mountWebOrNull(UiDefinition { LoadingIndicator() }, snapshot, viewport))
            loading.value = true
            host.render(viewport)
            assertFalse(progress.hasAttribute("value"))
            assertFalse(progress.hasAttribute("aria-valuetext"))
        }
    }

    @Test
    @OptIn(InternalStrataRuntimeApi::class)
    fun expandedSlotHighlightsOnlyItsPaintedArea() {
        val runtime = WebComponentRuntime()
        val session = createRuntimeUiSession { ComponentRuntimeBridge.evaluate(runtime) { Slot() } }
        val size = Constraints.fixed(39, 35)

        fun move(
            x: Int,
            y: Int,
        ): List<DrawCommand> {
            session.dispatchPointer(PointerEvent.Move(IntOffset(x, y)))
            return session.frame(size).drawCommands
        }
        try {
            session.attach()
            val initial = session.frame(size).drawCommands
            assertEquals(initial, move(9, 8))
            val hovered = move(10, 8)
            assertNotEquals(initial, hovered)
            assertEquals(hovered, move(27, 25))
            assertEquals(initial, move(28, 25))
            assertEquals(initial, move(15, 26))
        } finally {
            session.close()
        }
    }

    @Test
    fun containerAndPortableItemsShrinkWhileBoundItemsRemainInactive() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(300, 200)
        val bound = mutableStateOf(false)
        val screen =
            UiDefinition {
                Stack(Modifier.menuBackground()) {
                    Stack(Modifier.containerBackground(rows = 2)) {
                        Slot(if (bound.value) Slots.activeMenu(0) else null) {
                            check(bound.value.not())
                            Text("Item")
                        }
                    }
                }
            }
        mountWeb(screen, root, viewport).use { host ->
            val panel = root.children.item(1) as HTMLElement
            assertEquals("176px", panel.style.width)
            assertEquals("150px", panel.style.height)
            assertEquals("16px", (root.lastElementChild as HTMLElement).style.width)
            assertEquals("Item", root.textContent)
            host.render(IntSize(8, 9))
            assertEquals("6px", (root.lastElementChild as HTMLElement).style.width)
            assertEquals("7px", (root.lastElementChild as HTMLElement).style.height)
            bound.value = true
            host.render(viewport)
            assertEquals("", root.textContent)
            assertNull(root.querySelector("[data-strata-owner]"))
            bound.value = false
            host.render(viewport)
            assertEquals("Item", root.textContent)
        }
    }
}

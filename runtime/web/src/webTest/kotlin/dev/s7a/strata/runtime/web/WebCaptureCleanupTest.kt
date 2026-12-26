package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerHoverEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onCapturedPointerEvent
import dev.s7a.strata.modifier.onHover
import dev.s7a.strata.modifier.onPointerEvent
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Exercises native reset listeners in a browser with a live captured gesture.
 */
internal class WebCaptureCleanupTest {
    @Test
    fun otherPointerIdsAndButtonsLeaveTheActiveDragIntact() {
        val root = document.createElement("div") as HTMLElement
        val drags = mutableListOf<Double>()
        var cancellations = 0
        var released = 0
        var captures = 0
        observeCapture(root) { captures++ }
        val definition =
            UiDefinition {
                Spacer(
                    Modifier.onCapturedPointerEvent(onCancel = { cancellations++ }) { event, _ ->
                        if (event is PointerEvent.Drag) drags.add(event.deltaX)
                        if (event is PointerEvent.Release) released++
                        InputResult.Consumed
                    },
                )
            }
        mountWeb(definition, root, IntSize(100, 60)).use {
            fun send(
                type: String,
                id: Int,
                x: Int,
                button: Short = 0,
            ) {
                val event = MouseEvent(type, MouseEventInit(clientX = x, clientY = 8, button = button))
                assignPointer(event, id)
                root.dispatchEvent(event)
            }
            send("pointerdown", 7, 4)
            send("pointermove", 8, 50)
            send("pointerup", 8, 50)
            send("pointercancel", 8, 50)
            send("lostpointercapture", 8, 50)
            send("pointermove", 7, 6)
            send("pointerup", 7, 150, button = 2)
            send("pointermove", 7, 140)
            send("pointerup", 7, 140)
            send("lostpointercapture", 7, 140)
            assertEquals(listOf(2.0, 134.0), drags)
            assertEquals(1, released)
            assertEquals(0, cancellations)
            assertEquals(0, captures)
        }
    }

    @Test
    fun aReleaseOutsideTheRootEndsAnUncapturedPress() {
        val root = document.createElement("div") as HTMLElement
        val moves = mutableListOf<PointerEvent>()
        val definition =
            UiDefinition {
                Spacer(
                    Modifier.onPointerEvent { event, _ ->
                        moves.add(event)
                        InputResult.Ignored
                    },
                )
            }
        mountWeb(definition, root, IntSize(100, 60)).use {
            val init = MouseEventInit(clientX = 8, clientY = 8)
            root.dispatchEvent(MouseEvent("pointerdown", init))
            root.dispatchEvent(MouseEvent("pointermove", init))
            assertTrue(moves.last() is PointerEvent.Drag)
            window.dispatchEvent(MouseEvent("pointerup", init))
            root.dispatchEvent(MouseEvent("pointermove", init))
            assertTrue(moves.last() is PointerEvent.Move)
        }
    }

    @Test
    fun crossingTheRootBoundaryEndsHoverWithoutBlurringTheScreen() {
        val root = document.createElement("div") as HTMLElement
        val events = mutableListOf<PointerHoverEvent>()
        val definition = UiDefinition { Spacer(Modifier.onHover { events.add(it) }) }
        checkNotNull(document.body).appendChild(root)
        try {
            mountWeb(definition, root, IntSize(100, 60)).use {
                root.focus()
                val bounds = root.getBoundingClientRect()
                val inside = MouseEventInit(clientX = bounds.left.toInt() + 10, clientY = bounds.top.toInt() + 4)
                val outside = MouseEventInit(clientX = bounds.right.toInt() + 2, clientY = bounds.top.toInt() + 4)
                root.dispatchEvent(MouseEvent("pointermove", inside))
                root.dispatchEvent(MouseEvent("pointerleave", outside))
                root.dispatchEvent(MouseEvent("pointermove", inside))
                assertEquals(listOf(PointerHoverEvent.Enter, PointerHoverEvent.Exit, PointerHoverEvent.Enter), events)
                assertSame(root, document.activeElement)
            }
        } finally {
            root.remove()
        }
    }

    @Test
    fun blurAndPointerCancellationClearObservedDragStateOnce() {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val dragging = mutableStateOf(false)
        var cancellations = 0
        val definition =
            UiDefinition {
                dragging.value
                Spacer(
                    Modifier.onCapturedPointerEvent(onCancel = {
                        cancellations++
                        dragging.value = false
                    }) { _, _ ->
                        dragging.value = true
                        InputResult.Consumed
                    },
                )
            }
        val size = IntSize(100, 60)
        val host = mountWeb(definition, root, size)
        try {
            fun start() {
                val bounds = root.getBoundingClientRect()
                val init = MouseEventInit(clientX = bounds.left.toInt() + 4, clientY = bounds.top.toInt() + 4, cancelable = true)
                root.dispatchEvent(MouseEvent("pointerdown", init))
                assertTrue(dragging.value)
            }
            start()
            window.dispatchEvent(Event("blur"))
            assertFalse(dragging.value)
            start()
            root.dispatchEvent(Event("pointercancel"))
            root.dispatchEvent(Event("lostpointercapture"))
            assertFalse(dragging.value)
            assertEquals(2, cancellations)
            host.render(size)
        } finally {
            host.close()
            root.remove()
        }
    }
}

private fun observeCapture(
    root: HTMLElement,
    onCapture: () -> Unit,
): Unit = js("root.setPointerCapture = onCapture")

private fun assignPointer(
    event: MouseEvent,
    id: Int,
): Unit = js("event.pointerId = id")

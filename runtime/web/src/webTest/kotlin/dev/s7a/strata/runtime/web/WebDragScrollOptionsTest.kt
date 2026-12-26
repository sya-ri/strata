@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.DragScrollOptions
import dev.s7a.strata.component.ScrollArea
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.onHover
import dev.s7a.strata.modifier.onPointerEvent
import dev.s7a.strata.modifier.onPress
import dev.s7a.strata.modifier.onRelease
import dev.s7a.strata.modifier.size
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.ComponentRuntimeBridge
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.WheelEvent
import org.w3c.dom.events.WheelEventInit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies that Web primary-pointer scrolling uses the same configured recognition and inertia as core.
 */
internal class WebDragScrollOptionsTest {
    @Test
    fun capturedTouchMovementKeepsItsDirectionAcrossTheWholeCoordinateRange() =
        withTouchScroll { scroll, taps ->
            send("pointerdown", 10)
            send("pointermove", Int.MIN_VALUE)
            assertEquals(scroll.metrics.maximumOffset, scroll.metrics.offset)
            send("pointermove", Int.MAX_VALUE)
            assertEquals(0.0, scroll.metrics.offset)
            send("pointerup", 10)
            assertEquals(scroll.metrics.maximumOffset, scroll.metrics.offset)
            assertTrue(taps.isEmpty())
        }

    @Test
    fun aTouchReleaseIncludesMovementAfterTheLastPointerSample() =
        withTouchScroll { scroll, taps ->
            send("pointerdown", 50)
            send("pointerup", 10)
            assertTrue(taps.isEmpty())
            assertEquals(40.0, scroll.metrics.offset)
            send("pointerdown", 50)
            send("pointermove", 43)
            send("pointerup", 40)
            assertEquals(50.0, scroll.metrics.offset)
            send("pointerdown", 20)
            send("pointerup", 18)
            assertEquals(listOf(IntOffset(10, 18)), taps)
        }

    @Test
    fun aTouchStartedOnAHoverObserverCannotPressItsReplacementHandler() {
        checkReplacementHandler { modifier, activate -> modifier.onPress { activate() } }
    }

    @Test
    fun aTouchStartedOnAHoverObserverCannotReleaseOnItsReplacementHandler() {
        checkReplacementHandler { modifier, activate -> modifier.onRelease { activate() } }
    }

    private fun checkReplacementHandler(handler: (Modifier, () -> Unit) -> Modifier) {
        val root = document.createElement("div") as HTMLElement
        val interactive = mutableStateOf(false)
        val runtime = WebComponentRuntime()
        var actions = 0
        createRuntimeUiSession {
            ComponentRuntimeBridge.evaluate(runtime) {
                val layer = Modifier.size(60, 20)
                Spacer(if (interactive.value) handler(layer) { actions++ } else layer.onHover {})
            }
        }.use { session ->
            session.attach()
            val constraints = Constraints.fixed(60, 20)
            session.frame(constraints)
            WebTouchGestures(root, session) { position ->
                session.dispatchPointer(PointerEvent.Press(position, PointerButton.Primary))
                session.dispatchPointer(PointerEvent.Release(position, PointerButton.Primary))
            }.use { touch ->
                touch.send("pointerdown", 10)
                interactive.value = true
                session.frame(constraints)
                touch.send("pointerup", 10)
                assertEquals(0, actions)
                touch.send("pointerdown", 10)
                touch.send("pointerup", 10)
                assertEquals(1, actions)
            }
        }
    }

    @Test
    fun aDeferredTouchCannotActivateADifferentRowAfterMovementOrReorder() {
        checkDeferredRow(null)
    }

    @Test
    fun passiveAndIgnoringOverlaysCannotMaskChangesToTheRowUnderATouch() {
        checkDeferredRow(Modifier.onHover {})
        checkDeferredRow(Modifier.onPointerEvent { _, _ -> InputResult.Ignored })
    }

    private fun checkDeferredRow(overlay: Modifier?) {
        val root = document.createElement("div") as HTMLElement
        val reverse = mutableStateOf(false)
        val actions = mutableListOf<Int>()
        val runtime = WebComponentRuntime()
        createRuntimeUiSession {
            ComponentRuntimeBridge.evaluate(runtime) {
                Stack {
                    Column {
                        for (id in if (reverse.value) listOf(2, 1) else listOf(1, 2)) {
                            Spacer(Modifier.size(60, 20).onActivate { actions += id }, key = ElementKey(id))
                        }
                    }
                    if (overlay != null) Spacer(Modifier.size(60, 40).then(overlay))
                }
            }
        }.use { session ->
            session.attach()
            val constraints = Constraints.fixed(60, 60)
            session.frame(constraints)
            WebTouchGestures(root, session) { position ->
                session.dispatchPointer(PointerEvent.Press(position, PointerButton.Primary))
                session.dispatchPointer(PointerEvent.Release(position, PointerButton.Primary))
            }.use { touch ->
                touch.send("pointerdown", 19)
                touch.send("pointerup", 21)
                touch.send("pointerdown", 10)
                reverse.value = true
                session.frame(constraints)
                touch.send("pointerup", 10)
                assertEquals(emptyList(), actions)
                touch.send("pointerdown", 10)
                session.frame(constraints)
                touch.send("pointerup", 12)
                assertEquals(listOf(2), actions)
            }
        }
    }

    private fun WebTouchGestures.send(
        type: String,
        y: Int,
    ) {
        val event = touchEvent(type)
        assertTrue(handle(event, IntOffset(10, y)))
    }

    private fun withTouchScroll(action: WebTouchGestures.(ScrollState, List<IntOffset>) -> Unit) {
        val root = document.createElement("div") as HTMLElement
        val scroll = ScrollState()
        val taps = mutableListOf<IntOffset>()
        val runtime = WebComponentRuntime()
        createRuntimeUiSession {
            ComponentRuntimeBridge.evaluate(runtime) {
                ScrollArea(scroll) { Spacer(Modifier.size(20, 200)) }
            }
        }.use { session ->
            session.attach()
            session.frame(Constraints.fixed(100, 60), FrameTime(0))
            WebTouchGestures(root, session) { taps.add(it) }.use { touch ->
                touch.action(scroll, taps)
            }
        }
    }

    @Test
    fun nativePageWheelConversionSaturatesBeforeTheRuntimeEventIsConstructed() {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val scroll = ScrollState()
        val definition =
            UiDefinition {
                ScrollArea(scroll) { Spacer(Modifier.size(20, 200)) }
            }
        val host = mountWeb(definition, root, IntSize(100, 60))
        try {
            val bounds = root.getBoundingClientRect()
            val init =
                WheelEventInit(
                    clientX = bounds.left.toInt() + 4,
                    clientY = bounds.top.toInt() + 4,
                    deltaY = Double.MAX_VALUE,
                    deltaMode = 2,
                    cancelable = true,
                )
            val wheel = WheelEvent("wheel", init)
            root.dispatchEvent(wheel)
            assertTrue(wheel.defaultPrevented)
            assertEquals(scroll.metrics.maximumOffset, scroll.metrics.offset)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun insetAndWheelMovementSaturateAtTheRepresentableContentRange() {
        val scroll = ScrollState()
        val runtime = WebComponentRuntime()
        val session =
            createRuntimeUiSession {
                ComponentRuntimeBridge.evaluate(runtime) {
                    ScrollArea(scroll) { Spacer(Modifier.size(20, Int.MAX_VALUE)) }
                }
            }
        try {
            session.attach()
            val constraints = Constraints.fixed(40, 20)
            session.frame(constraints, FrameTime(0))
            assertEquals(Int.MAX_VALUE, scroll.metrics.contentExtent)
            session.dispatchPointer(PointerEvent.Scroll(IntOffset(10, 5), 0.0, Double.MAX_VALUE))
            assertEquals((Int.MAX_VALUE - 20).toDouble(), scroll.metrics.offset)
            session.frame(constraints, FrameTime(1))
        } finally {
            session.close()
        }
    }

    @Test
    fun observingHoverOutsideTheViewportDoesNotTurnASwipeIntoAPress() {
        val scroll = ScrollState()
        val runtime = WebComponentRuntime()
        var presses = 0
        var transitions = 0
        createRuntimeUiSession {
            ComponentRuntimeBridge.evaluate(runtime) {
                Stack {
                    ScrollArea(scroll, Modifier.size(100, 60)) {
                        Column {
                            Button("Row", width = 80, modifier = Modifier.onActivate { presses++ })
                            Spacer(Modifier.size(80, 180))
                        }
                    }
                    Spacer(Modifier.size(100, 60).onHover { transitions++ })
                }
            }
        }.use { session ->
            session.attach()
            session.frame(Constraints.fixed(100, 60))
            val start = IntOffset(20, 10)
            val end = IntOffset(20, -10)
            session.dispatchPointer(PointerEvent.Move(start))
            session.dispatchPointer(PointerEvent.Press(start, PointerButton.Primary))
            session.dispatchPointer(PointerEvent.Drag(end, PointerButton.Primary, 0.0, -20.0))
            session.dispatchPointer(PointerEvent.Release(end, PointerButton.Primary))
            assertEquals(2, transitions)
            assertEquals(0, presses)
            assertEquals(20.0, scroll.metrics.offset)
        }
    }

    @Test
    fun primaryPointerPoliciesControlImmediateActivationDraggingAndReleasedMotion() {
        val policies = listOf(DragScrollOptions.Disabled, DragScrollOptions.Enabled(inertia = DragScrollOptions.Inertia.Disabled), DragScrollOptions.Default)
        for (options in policies) {
            val scroll = ScrollState(options)
            var clicks = 0
            val runtime = WebComponentRuntime()
            val session =
                createRuntimeUiSession {
                    ComponentRuntimeBridge.evaluate(runtime) {
                        ScrollArea(scroll, Modifier.size(100, 60)) {
                            Column {
                                Button("Row", width = 80, modifier = Modifier.onActivate { clicks++ })
                                Spacer(Modifier.size(80, 180))
                            }
                        }
                    }
                }
            try {
                session.attach()
                val constraints = Constraints.fixed(100, 60)
                session.frame(constraints, FrameTime(0))
                session.dispatchPointer(PointerEvent.Press(IntOffset(20, 10), PointerButton.Primary))
                assertEquals(if (options is DragScrollOptions.Enabled) 0 else 1, clicks)
                session.frame(constraints, FrameTime(16_000_000))
                session.dispatchPointer(PointerEvent.Drag(IntOffset(20, -10), PointerButton.Primary, 0.0, -20.0))
                session.dispatchPointer(PointerEvent.Release(IntOffset(20, -10), PointerButton.Primary))
                val released = scroll.metrics.offset
                assertEquals(if (options is DragScrollOptions.Enabled) 20.0 else 0.0, released)
                session.frame(constraints, FrameTime(80_000_000))
                if (options is DragScrollOptions.Enabled && options.inertia is DragScrollOptions.Inertia.Enabled) {
                    assertTrue(released < scroll.metrics.offset)
                } else {
                    assertEquals(released, scroll.metrics.offset)
                }
            } finally {
                session.close()
            }
        }
    }
}

private fun touchEvent(type: String): Event = js("new PointerEvent(type, {pointerId: 1, pointerType: 'touch'})")

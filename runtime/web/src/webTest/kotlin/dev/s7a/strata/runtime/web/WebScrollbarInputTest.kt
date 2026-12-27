@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.Scrollbar
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.runtime.spi.RuntimeUiSession
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.ComponentRuntimeBridge
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Exercises the retained scrollbar through browser-hosted input dispatch and the shared viewport state.
 */
internal class WebScrollbarInputTest {
    @Test
    fun trackPressMovesImmediatelyAndCanDragOutsideTheTrack() {
        withBar { session, state ->
            val middle = IntOffset(1, 50)
            assertEquals(InputResult.Consumed, session.dispatchPointer(PointerEvent.Press(middle, PointerButton.Primary)))
            assertEquals(40.0, state.metrics.offset)
            session.dispatchPointer(PointerEvent.Drag(IntOffset(5, 150), PointerButton.Primary, 4.0, 100.0))
            assertEquals(80.0, state.metrics.offset)
            session.dispatchPointer(PointerEvent.Release(IntOffset(5, 150), PointerButton.Primary))
            session.dispatchPointer(PointerEvent.Press(IntOffset(1, 0), PointerButton.Primary))
            assertEquals(0.0, state.metrics.offset)
        }
    }

    @Test
    fun unrelatedButtonsCannotMoveOrReleaseTheCapturedThumb() {
        withBar { session, state ->
            state.scrollTo(0.75)
            val start = IntOffset(1, 2)
            val end = IntOffset(1, 22)
            session.dispatchPointer(PointerEvent.Press(start, PointerButton.Primary))
            assertEquals(InputResult.Ignored, session.dispatchPointer(PointerEvent.Drag(end, PointerButton.Secondary, 0.0, 20.0)))
            session.dispatchPointer(PointerEvent.Release(end, PointerButton.Secondary))
            assertEquals(0.75, state.metrics.offset)
            session.dispatchPointer(PointerEvent.Drag(end, PointerButton.Primary, 0.0, 20.0))
            assertEquals(20.75, state.metrics.offset)
        }
    }

    @Test
    fun aCollapsedTrackCannotKeepDraggingAfterRestoration() {
        withBar { session, state ->
            session.dispatchPointer(PointerEvent.Press(IntOffset(1, 2), PointerButton.Primary))
            session.frame(Constraints.fixed(0, 100))
            val drag = PointerEvent.Drag(IntOffset(1, 22), PointerButton.Primary, 0.0, 20.0)
            session.dispatchPointer(drag)
            assertEquals(0.0, state.metrics.offset)
            session.frame(Constraints.fixed(6, 100))
            session.dispatchPointer(drag)
            assertEquals(0.0, state.metrics.offset)
        }
    }

    @Test
    fun aDetachedScrollbarCannotRewriteThePositionForItsNextViewport() {
        withBar(attached = false) { session, state ->
            state.scrollTo(7.5)
            val wheel = PointerEvent.Scroll(IntOffset(1, 2), 0.0, 2.0)
            val result = session.dispatchPointer(wheel)
            assertEquals(7.5, state.metrics.offset)
            assertEquals(InputResult.Ignored, result)
        }
    }

    private fun withBar(
        attached: Boolean = true,
        test: (RuntimeUiSession, ScrollState) -> Unit,
    ) {
        val state = ScrollState()
        val runtime = WebComponentRuntime()
        val viewport = if (attached) state.observeViewport {} else null
        if (viewport != null) state.updateGeometry(20, 100, viewport)
        val session = createRuntimeUiSession { ComponentRuntimeBridge.evaluate(runtime) { Scrollbar(state) } }
        try {
            session.attach()
            session.frame(Constraints.fixed(6, 100))
            test(session, state)
        } finally {
            session.close()
            viewport?.close()
        }
    }
}

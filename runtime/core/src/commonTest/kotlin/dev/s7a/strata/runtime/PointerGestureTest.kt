package dev.s7a.strata.runtime

import dev.s7a.strata.component.PanZoomFit
import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.TiledImage
import dev.s7a.strata.component.TiledImageLevel
import dev.s7a.strata.component.TiledImageSource
import dev.s7a.strata.component.TiledImageTile
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.component.VirtualList
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerGesture
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onPress
import dev.s7a.strata.modifier.panZoom
import dev.s7a.strata.modifier.scaleToFit
import dev.s7a.strata.modifier.size
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Exercises recognized navigation through the real committed tree on JVM and JavaScript.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class PointerGestureTest {
    private val source =
        object : TiledImageSource {
            override val bounds = LongRect(0, 0, 100, 100)
            override val levels = listOf(TiledImageLevel(IntSize(16, 16), 1))

            override fun tile(id: TiledImageTileId): StateSource<TiledImageTile> = StateSource { StateSubscription(StateSnapshot(StateRevision(0), TiledImageTile.Empty)) {} }
        }

    @Test
    fun panAndZoomUseTheViewReceivingInputWhenTheReferenceHasADifferentSize() {
        val state = PanZoomState(initialZoom = 2.0)

        fun view() =
            createRuntimeUiSession {
                evaluateComponentTree {
                    TiledImage(source, state, IntSize(100, 100), modifier = Modifier.panZoom(state, zoomStep = 2.0))
                }
            }
        view().use { reference ->
            view().use { large ->
                reference.attach()
                large.attach()
                val size = Constraints.fixed(200, 200)
                val anchor = IntOffset(140, 100)
                reference.frame(Constraints.fixed(100, 100))
                large.frame(size)
                assertEquals(2.0, state.metrics.scale)
                large.dispatchPointerGesture(PointerGesture.Pan(anchor, 20.0, 0.0))
                assertEquals(45.0, state.metrics.center.x)
                large.frame(size)
                large.dispatchPointerGesture(PointerGesture.Zoom(anchor, 2.0))
                assertEquals(50.0, state.metrics.center.x)
                assertEquals(50.0, state.metrics.center.y)
                assertEquals(4.0, state.metrics.zoom)
                large.frame(size)
                large.dispatchPointer(PointerEvent.Scroll(anchor, 0.0, 1.0))
                assertEquals(45.0, state.metrics.center.x)
                assertEquals(2.0, state.metrics.zoom)
            }
        }
    }

    @Test
    fun aReusedNavigationModifierTracksEachFitAndItsResizedDragScale() {
        val state = PanZoomState(initialZoom = 2.0)
        val shared = Modifier.panZoom(state)

        fun view(fit: PanZoomFit) =
            createRuntimeUiSession {
                evaluateComponentTree { TiledImage(source, state, IntSize(100, 100), fit, modifier = shared) }
            }
        view(PanZoomFit.Contain).use { reference ->
            view(PanZoomFit.Cover).use { other ->
                reference.attach()
                other.attach()
                val wide = Constraints.fixed(200, 100)
                reference.frame(wide)
                other.frame(wide)
                val start = IntOffset(50, 50)
                val button = PointerButton.Primary
                other.dispatchPointer(PointerEvent.Press(start, button))
                other.dispatchPointer(PointerEvent.Drag(IntOffset(50, 70), button, 0.0, 20.0))
                assertEquals(45.0, state.metrics.center.y)
                other.frame(Constraints.fixed(100, 100))
                other.dispatchPointer(PointerEvent.Drag(IntOffset(50, 90), button, 0.0, 20.0))
                other.dispatchPointer(PointerEvent.Release(IntOffset(50, 90), button))
                assertEquals(35.0, state.metrics.center.y)
            }
        }
    }

    @Test
    fun aCollapsedImageCannotPanAnotherViewThroughAnOldCapture() {
        val state = PanZoomState(initialZoom = 2.0)
        val size = Constraints.fixed(100, 100)
        val button = PointerButton.Primary
        val start = IntOffset(30, 40)
        val end = IntOffset(50, 40)

        fun view() =
            createRuntimeUiSession {
                evaluateComponentTree { TiledImage(source, state, IntSize(100, 100), modifier = Modifier.panZoom(state)) }
            }
        view().use { reference ->
            view().use { other ->
                reference.attach()
                other.attach()
                reference.frame(size)
                other.frame(size)
                other.dispatchPointer(PointerEvent.Press(start, button))
                other.frame(Constraints.fixed(0, 100))
                other.dispatchPointer(PointerEvent.Drag(end, button, 20.0, 0.0))
                assertEquals(50.0, state.metrics.center.x)
                other.frame(size)
                other.dispatchPointer(PointerEvent.Drag(end, button, 20.0, 0.0))
                other.dispatchPointer(PointerEvent.Release(end, button))
                assertEquals(50.0, state.metrics.center.x)
                other.dispatchPointer(PointerEvent.Press(start, button))
                other.dispatchPointer(PointerEvent.Drag(end, button, 20.0, 0.0))
                other.dispatchPointer(PointerEvent.Release(end, button))
                assertEquals(40.0, state.metrics.center.x)
            }
        }
    }

    @Test
    fun aCollapsedListEndsBothActiveDragsAndReleasedMomentum() {
        val size = Constraints.fixed(80, 40)
        val button = PointerButton.Primary
        val start = IntOffset(10, 30)
        val end = IntOffset(10, 10)
        for (released in listOf(true, false)) {
            val state = VirtualListState<Int>()
            createRuntimeUiSession {
                evaluateComponentTree {
                    VirtualList(100, { it }, { it }, state, IntSize(80, 40), 10) { Spacer() }
                }
            }.use { session ->
                session.attach()
                session.frame(size, FrameTime(0))
                session.dispatchPointer(PointerEvent.Press(start, button))
                session.frame(size, FrameTime(16_000_000))
                session.dispatchPointer(PointerEvent.Drag(end, button, 0.0, -20.0))
                assertEquals(20.0, state.scrollState.metrics.offset)
                if (released) session.dispatchPointer(PointerEvent.Release(end, button))
                session.frame(Constraints.fixed(80, 0))
                if (released.not()) {
                    session.dispatchPointer(PointerEvent.Drag(IntOffset(10, -10), button, 0.0, -20.0))
                    assertEquals(20.0, state.scrollState.metrics.offset)
                    session.frame(size)
                    session.dispatchPointer(PointerEvent.Drag(end, button, 0.0, -10.0))
                    session.dispatchPointer(PointerEvent.Release(end, button))
                }
                session.frame(size, FrameTime(48_000_000))
                assertEquals(20.0, state.scrollState.metrics.offset, "Released before collapse = $released")
                session.dispatchPointer(PointerEvent.Press(start, button))
                session.dispatchPointer(PointerEvent.Drag(end, button, 0.0, -20.0))
                session.dispatchPointer(PointerEvent.Release(end, button))
                assertEquals(40.0, state.scrollState.metrics.offset)
            }
        }
    }

    @Test
    fun panAndPinchRespectScaleWithoutSynthesizingActivation() {
        val state = PanZoomState(initialZoom = 2.0)
        var activated = 0
        createRuntimeUiSession {
            evaluateComponentTree {
                TiledImage(source, state, IntSize(100, 100), modifier = Modifier.scaleToFit(IntSize(100, 100), allowUpscaling = true).panZoom(state).onPress { activated += 1 })
            }
        }.use { session ->
            session.attach()
            session.frame(Constraints.fixed(200, 200))
            assertEquals(InputResult.Consumed, session.dispatchPointerGesture(PointerGesture.Pan(IntOffset(50, 50), 20.0, 0.0)))
            assertEquals(45.0, state.metrics.center.x)
            assertEquals(InputResult.Consumed, session.dispatchPointerGesture(PointerGesture.Zoom(IntOffset(100, 100), 2.0)))
            assertEquals(4.0, state.metrics.zoom)
            assertEquals(0, activated)
            assertEquals(InputResult.Ignored, session.dispatchPointerGesture(PointerGesture.Pan(IntOffset(200, 50), 10.0, 0.0)))
        }
    }

    @Test
    fun deferredHitsUseCurrentClippedGeometryWithoutInvokingActions() {
        val state = VirtualListState<Int>()
        var actions = 0
        val top = IntOffset(5, 5)
        val next = IntOffset(5, 15)
        createRuntimeUiSession {
            evaluateComponentTree {
                VirtualList(100, { it }, { it }, state, IntSize(80, 40), 10) {
                    Spacer(Modifier.size(80, 10).onPress { actions += 1 })
                }
            }
        }.use { session ->
            session.attach()
            assertTrue(session.pointerTargetsAt(top).isEmpty())
            session.frame(Constraints.fixed(80, 40))
            val first = session.pointerTargetsAt(top)
            val second = session.pointerTargetsAt(next)
            assertTrue(first.isNotEmpty())
            assertTrue(second.isNotEmpty())
            assertNotEquals(first, second)
            state.scrollState.scrollTo(10.0)
            assertEquals(second, session.pointerTargetsAt(top))
            assertTrue(session.pointerTargetsAt(IntOffset(5, 40)).isEmpty())
            assertEquals(0, actions)
            session.detach()
            assertFailsWith<IllegalStateException> { session.pointerTargetsAt(top) }
            session.attach()
            assertTrue(session.pointerTargetsAt(top).isEmpty())
        }
    }

    @Test
    fun virtualListSwipesMoveItsViewportWithoutActivatingRows() {
        val state = VirtualListState<Int>()
        var activated = 0
        createRuntimeUiSession {
            evaluateComponentTree {
                VirtualList(100, { it }, { it }, state, IntSize(80, 40), 10) {
                    Spacer(Modifier.size(80, 10).onPress { activated += 1 })
                }
            }
        }.use { session ->
            session.attach()
            session.frame(Constraints.fixed(80, 40))
            assertEquals(InputResult.Consumed, session.dispatchPointerGesture(PointerGesture.Pan(IntOffset(5, 5), 0.0, -25.0)))
            session.frame(Constraints.fixed(80, 40))
            assertEquals(25.0, state.scrollState.metrics.offset)
            assertEquals(0, activated)
        }
    }

    @Test
    fun invalidNativeNavigationIsRejectedBeforeDispatch() {
        assertFailsWith<IllegalArgumentException> { PointerGesture.Pan(IntOffset.Zero, Double.NaN, 0.0) }
        assertFailsWith<IllegalArgumentException> { PointerGesture.Zoom(IntOffset.Zero, 0.0) }
    }
}

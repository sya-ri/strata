@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.Observe
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerHoverEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onHover
import dev.s7a.strata.modifier.onMove
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.node.ChildTransform
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.TooltipModifier
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.state.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Exercises auxiliary-root timing, geometry, state and ownership on JVM and JavaScript.
 */
internal class TooltipContentTest {
    @Test
    fun onlyTheTopmostTooltipRunsItsDelayWhileOverlappingObserversStillReceiveHover() {
        val back = RootOverlayProbe(IntSize(3, 3))
        val front = RootOverlayProbe(IntSize(3, 3))
        back.paint = { it.fillRectangle(IntRect(0, 0, 3, 3), ArgbColor(1)) }
        front.paint = { it.fillRectangle(IntRect(0, 0, 3, 3), ArgbColor(2)) }
        val events = mutableListOf<PointerHoverEvent>()
        val session =
            createRuntimeUiSession {
                evaluateComponentTree {
                    Stack(Modifier.size(40, 30)) {
                        Spacer(Modifier.size(18, 10).then(TooltipModifier(back.element(), 100)).onHover { events += it })
                        Spacer(Modifier.size(8, 10).then(TooltipModifier(front.element(), 500)))
                    }
                }
            }
        val viewport = Constraints.fixed(40, 30)

        fun colors(millis: Long): List<ArgbColor> =
            session
                .frame(viewport, FrameTime(millis * 1_000_000))
                .drawCommands
                .filterIsInstance<DrawCommand.FillRectangle>()
                .map { it.color }

        session.attach()
        try {
            colors(0)
            session.dispatchPointer(PointerEvent.Move(IntOffset(2, 2)))
            assertTrue(colors(0).isEmpty())
            assertTrue(colors(499).isEmpty())
            assertEquals(listOf(ArgbColor(2)), colors(500))
            assertEquals(0, back.paintCalls)
            session.dispatchPointer(PointerEvent.Move(IntOffset(8, 2)))
            assertTrue(colors(501).isEmpty())
            assertTrue(colors(600).isEmpty())
            assertEquals(listOf(ArgbColor(1)), colors(601))
            session.dispatchPointer(PointerEvent.Move(IntOffset(2, 2)))
            assertTrue(colors(602).isEmpty())
            assertEquals(listOf(ArgbColor(2)), colors(1102))
            assertEquals(listOf(PointerHoverEvent.Enter), events)
            session.dispatchPointer(PointerEvent.Move(IntOffset(18, 2)))
            assertTrue(colors(1103).isEmpty())
            assertEquals(listOf(PointerHoverEvent.Enter, PointerHoverEvent.Exit), events)
        } finally {
            session.close()
        }
        assertEquals(1, front.disposeCalls)
        assertEquals(1, back.disposeCalls)
    }

    @Test
    fun childTooltipWinsOverAncestorUntilThePointerLeavesTheChild() {
        val outer = RootOverlayProbe(IntSize(3, 3))
        val inner = RootOverlayProbe(IntSize(3, 3))
        val session =
            createRuntimeUiSession {
                evaluateComponentTree {
                    Stack(Modifier.size(24, 18).then(TooltipModifier(outer.element(), 0))) {
                        Spacer(Modifier.size(8, 8).then(TooltipModifier(inner.element(), 0)))
                    }
                }
            }
        val viewport = Constraints.fixed(40, 30)
        session.attach()
        try {
            session.frame(viewport, FrameTime(0))
            session.dispatchPointer(PointerEvent.Move(IntOffset(2, 2)))
            session.frame(viewport, FrameTime(1))
            assertEquals(1, inner.paintCalls)
            assertEquals(0, outer.paintCalls)
            session.dispatchPointer(PointerEvent.Move(IntOffset(9, 2)))
            session.frame(viewport, FrameTime(2))
            assertEquals(1, outer.paintCalls)
            session.detach()
            session.attach()
            session.frame(viewport, FrameTime(3))
            assertEquals(1, outer.paintCalls)
        } finally {
            session.close()
        }
    }

    @Test
    fun delayedContentPaintsAfterTheScreenAndResetsAcrossDetach() {
        val probe = RootOverlayProbe(IntSize(10, 6))
        probe.paint = { it.fillRectangle(IntRect(0, 0, 10, 6), ArgbColor(7)) }
        val session =
            createRuntimeUiSession {
                evaluateComponentTree {
                    Stack(Modifier.size(40, 30).background(ArgbColor(1))) {
                        Spacer(Modifier.size(4, 4).then(TooltipModifier(probe.element(), 500)))
                    }
                }
            }
        session.attach()
        val constraints = Constraints.fixed(40, 30)
        session.frame(constraints, FrameTime(0))
        session.dispatchPointer(PointerEvent.Move(IntOffset(1, 1)))
        val waiting = session.frame(constraints, FrameTime(0))
        assertEquals(0, probe.paintCalls)
        assertSame(waiting, session.frame(constraints, FrameTime(499_999_999)))
        val visible = session.frame(constraints, FrameTime(500_000_000))
        assertEquals(listOf(ArgbColor(1), ArgbColor(7)), visible.drawCommands.filterIsInstance<DrawCommand.FillRectangle>().map { it.color })
        assertEquals(
            IntRect(0, 8, 10, 14),
            visible.drawCommands
                .filterIsInstance<DrawCommand.FillRectangle>()
                .last()
                .bounds,
        )
        assertSame(visible, session.frame(constraints, FrameTime(600_000_000)))
        session.detach()
        session.attach()
        assertEquals(waiting.drawCommands, session.frame(constraints, FrameTime(700_000_000)).drawCommands)
        assertEquals(0, probe.disposeCalls)
        session.close()
        assertEquals(1, probe.detachCalls)
        assertEquals(1, probe.disposeCalls)
    }

    @Test
    fun overlayRepositionsAtViewportEdgesAndNeverReceivesInput() {
        var overlayEvents = 0
        var anchorEvents = 0
        val overlay =
            evaluateComponentTree {
                Spacer(
                    Modifier.size(10, 6).background(ArgbColor(7)).onMove { _, _ ->
                        overlayEvents += 1
                        InputResult.Consumed
                    },
                )
            }
        val session =
            createRuntimeUiSession {
                evaluateComponentTree {
                    Stack(Modifier.size(40, 30).padding(left = 35, top = 24)) {
                        Spacer(
                            Modifier.size(4, 4).then(TooltipModifier(overlay, 0)).onMove { _, _ ->
                                anchorEvents += 1
                                InputResult.Consumed
                            },
                        )
                    }
                }
            }
        session.attach()
        val constraints = Constraints.fixed(40, 30)
        session.frame(constraints)
        session.dispatchPointer(PointerEvent.Move(IntOffset(36, 25)))
        val frame = session.frame(constraints)
        assertEquals(IntSize(40, 30), frame.size)
        assertEquals(
            IntRect(30, 14, 40, 20),
            frame.drawCommands
                .filterIsInstance<DrawCommand.FillRectangle>()
                .single()
                .bounds,
        )
        assertTrue(0 < anchorEvents)
        session.dispatchPointer(PointerEvent.Move(IntOffset(31, 15)))
        assertEquals(0, overlayEvents)
        assertTrue(session.frame(constraints).drawCommands.isEmpty())
        session.close()
    }

    @Test
    fun transformedAnchorEscapesAncestorClipsWithoutScalingItsContent() {
        val content = RootOverlayProbe(IntSize(6, 4))
        content.paint = { it.fillRectangle(IntRect(0, 0, 6, 4), ArgbColor(7)) }
        val anchor = evaluateComponentTree { Spacer(Modifier.size(8, 8).then(TooltipModifier(content.element(), 0))) }
        val clipped = RootOverlayProbe(IntSize(4, 4), IntOffset(1, 1), ChildTransform(0.5, DoubleOffset(0.0, 0.0)))
        val root = RootOverlayProbe(IntSize(40, 30))
        createRuntimeUiSession { root.element(listOf(clipped.element(listOf(anchor)))) }.use { session ->
            session.attach()
            val constraints = Constraints.fixed(40, 30)
            session.frame(constraints)
            session.dispatchPointer(PointerEvent.Move(IntOffset(2, 2)))
            val commands = session.frame(constraints).drawCommands
            val index = commands.indexOfFirst { it is DrawCommand.FillRectangle && it.color == ArgbColor(7) }
            assertTrue(0 <= index)
            assertEquals(IntRect(1, 9, 7, 13), (commands[index] as DrawCommand.FillRectangle).bounds)
            val clips =
                commands.take(index).sumOf {
                    when (it) {
                        is DrawCommand.PushClip -> 1
                        DrawCommand.PopClip -> -1
                        else -> 0
                    }
                }
            assertEquals(1, clips)
        }
    }

    @Test
    fun changingDelayRestartsTimingAndZeroDelayIsImmediate() {
        val delay = mutableStateOf(500L)
        val probe = RootOverlayProbe()
        createRuntimeUiSession {
            val currentDelay = delay.value
            evaluateComponentTree { Spacer(Modifier.then(TooltipModifier(probe.element(), currentDelay))) }
        }.use { session ->
            session.attach()
            val constraints = Constraints.fixed(20, 20)
            session.frame(constraints, FrameTime(0))
            session.dispatchPointer(PointerEvent.Move(IntOffset(1, 1)))
            session.frame(constraints, FrameTime(0))
            delay.value = 1000L
            session.frame(constraints, FrameTime(400_000_000))
            session.frame(constraints, FrameTime(1_000_000_000))
            assertEquals(0, probe.paintCalls)
            session.frame(constraints, FrameTime(1_400_000_000))
            assertEquals(1, probe.paintCalls)
            delay.value = 500L
            session.frame(constraints, FrameTime(1_500_000_000))
            val paintCalls = probe.paintCalls
            delay.value = 0L
            session.frame(constraints, FrameTime(1_500_000_000))
            assertEquals(paintCalls, probe.paintCalls)
            session.resetInputState()
            session.frame(constraints, FrameTime(1_500_000_000))
            session.dispatchPointer(PointerEvent.Move(IntOffset(1, 1)))
            session.frame(constraints, FrameTime(1_500_000_000))
            assertEquals(paintCalls, probe.paintCalls)
        }
    }

    @Test
    fun largeContentIsConstrainedToTheViewportAndResizesWithoutChangingTheAnchor() {
        val root =
            evaluateComponentTree {
                Spacer(Modifier.size(100, 100).background(ArgbColor(9)))
            }
        createRuntimeUiSession {
            evaluateComponentTree {
                Spacer(Modifier.size(4, 4).then(TooltipModifier(root, 0)))
            }
        }.use { session ->
            session.attach()
            val constraints = Constraints.fixed(30, 20)
            session.frame(constraints)
            session.dispatchPointer(PointerEvent.Move(IntOffset(1, 1)))
            assertEquals(
                IntRect(0, 0, 30, 20),
                session
                    .frame(constraints)
                    .drawCommands
                    .filterIsInstance<DrawCommand.FillRectangle>()
                    .single()
                    .bounds,
            )
            val resized = session.frame(Constraints.fixed(12, 10))
            assertEquals(
                IntRect(0, 0, 12, 10),
                resized.drawCommands
                    .filterIsInstance<DrawCommand.FillRectangle>()
                    .single()
                    .bounds,
            )
        }
    }

    @Test
    fun overlayPaintFailureKeepsThePrimaryFailureAndCleansBothTrees() {
        val failure = IllegalStateException("overlay paint")
        val cleanup = IllegalStateException("overlay disposal")
        val probe = RootOverlayProbe()
        probe.paint = { throw failure }
        probe.disposeFailure = cleanup
        val session =
            createRuntimeUiSession {
                evaluateComponentTree { Spacer(Modifier.then(TooltipModifier(probe.element(), 0))) }
            }
        session.attach()
        val constraints = Constraints.fixed(20, 20)
        session.frame(constraints)
        session.dispatchPointer(PointerEvent.Move(IntOffset(1, 1)))
        assertSame(failure, assertFailsWith<IllegalStateException> { session.frame(constraints) })
        assertTrue(cleanup in failure.suppressedExceptions)
        assertEquals(1, probe.disposeCalls)
        session.close()
        assertEquals(1, probe.disposeCalls)
    }

    @Test
    fun observedReplacementInvalidatesTheCachedFrame() {
        val source = StateSource { StateSubscription(StateSnapshot(StateRevision(0), Unit)) {} }
        val replacement = mutableStateOf(false)
        val first = RootOverlayProbe()
        val second = RootOverlayProbe()
        first.paint = { it.fillRectangle(IntRect(0, 0, 4, 4), ArgbColor(7)) }
        second.paint = { it.fillRectangle(IntRect(0, 0, 4, 4), ArgbColor(9)) }
        var declarations = 0
        createRuntimeUiSession {
            declarations += 1
            evaluateComponentTree {
                Stack(Modifier.size(40, 30)) {
                    Observe(source) {
                        val probe = if (replacement.value) second else first
                        Spacer(Modifier.size(4, 4).then(TooltipModifier(probe.element(), 0)))
                    }
                }
            }
        }.use { session ->
            session.attach()
            val constraints = Constraints.fixed(40, 30)
            session.frame(constraints)
            session.dispatchPointer(PointerEvent.Move(IntOffset(1, 1)))
            val visible = session.frame(constraints)
            assertSame(visible, session.frame(constraints))
            replacement.value = true
            val changed = session.frame(constraints)
            assertEquals(1, declarations)
            assertEquals(1, first.disposeCalls)
            val rectangles = changed.drawCommands.filterIsInstance<DrawCommand.FillRectangle>()
            assertEquals(ArgbColor(9), rectangles.single().color)
        }
        assertEquals(1, second.disposeCalls)
    }

    @Test
    fun contentReplacementKeepsHoverTimingAndCleansRemovedRootsOnce() {
        val first = RootOverlayProbe()
        val second = RootOverlayProbe()
        val replacement = mutableStateOf(false)
        val enabled = mutableStateOf(true)
        val session =
            createRuntimeUiSession {
                val probe = if (replacement.value) second else first
                evaluateComponentTree {
                    Spacer(Modifier.size(20, 20).then(if (enabled.value) Modifier.then(TooltipModifier(probe.element(), 500)) else Modifier))
                }
            }
        session.attach()
        val constraints = Constraints.fixed(30, 30)
        session.frame(constraints, FrameTime(0))
        session.dispatchPointer(PointerEvent.Move(IntOffset(1, 1)))
        session.frame(constraints, FrameTime(0))
        replacement.value = true
        session.frame(constraints, FrameTime(500_000_000))
        assertEquals(1, first.disposeCalls)
        assertEquals(1, second.paintCalls)
        enabled.value = false
        session.frame(constraints, FrameTime(600_000_000))
        assertEquals(1, second.disposeCalls)
        session.close()
        assertEquals(1, first.disposeCalls)
        assertEquals(1, second.disposeCalls)
    }
}

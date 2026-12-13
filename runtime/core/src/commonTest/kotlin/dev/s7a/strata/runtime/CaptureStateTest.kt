@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerHoverEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onCapturedPointerEvent
import dev.s7a.strata.modifier.onHover
import dev.s7a.strata.modifier.size
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Confines the capture cancellation mutation boundary to the interrupted gesture.
 */
internal class CaptureStateTest {
    private val constraints = Constraints(maxWidth = 8, maxHeight = 8)
    private val press = PointerEvent.Press(IntOffset.Zero, PointerButton.Primary)

    @Test
    fun resetDetachRemovalAndCloseCanAllEndAnObservedGestureOnce() {
        val dragging = mutableStateOf(false)
        val show = mutableStateOf(true)
        var cancellations = 0
        val session =
            createRuntimeUiSession {
                evaluateComponentTree {
                    val size = if (dragging.value) 6 else 3
                    val modifier = Modifier.size(size, size)
                    if (show.value) {
                        Spacer(
                            modifier.onCapturedPointerEvent(onCancel = {
                                cancellations++
                                dragging.value = false
                            }) { _, _ ->
                                dragging.value = true
                                InputResult.Consumed
                            },
                        )
                    } else {
                        Spacer(modifier)
                    }
                }
            }
        session.use {
            session.attach()

            fun start() {
                assertEquals(IntSize(3, 3), session.frame(constraints).size)
                assertEquals(InputResult.Consumed, session.dispatchPointer(press))
                assertEquals(IntSize(6, 6), session.frame(constraints).size)
            }
            start()
            session.resetInputState()
            session.resetInputState()
            assertFalse(dragging.value)
            start()
            session.detach()
            assertFalse(dragging.value)
            session.attach()
            start()
            show.value = false
            session.frame(constraints)
            assertFalse(dragging.value)
            assertEquals(IntSize(3, 3), session.frame(constraints).size)
            show.value = true
            start()
        }
        assertFalse(dragging.value)
        session.close()
        assertEquals(4, cancellations)
    }

    @Test
    fun aFailedFrameCancelsWithoutAddingAnUnrelatedCleanupFailure() {
        val dragging = mutableStateOf(false)
        val failure = IllegalArgumentException("Content failed")
        val session =
            createRuntimeUiSession {
                if (dragging.value) throw failure
                evaluateComponentTree {
                    Spacer(
                        Modifier.size(1, 1).onCapturedPointerEvent({ dragging.value = false }) { _, _ ->
                            dragging.value = true
                            InputResult.Consumed
                        },
                    )
                }
            }
        session.use {
            session.attach()
            session.frame(constraints)
            session.dispatchPointer(press)
            val thrown = assertFailsWith<IllegalArgumentException> { session.frame(constraints) }
            assertSame(failure, thrown)
            assertTrue(thrown.suppressedExceptions.isEmpty())
            assertFalse(dragging.value)
        }
    }

    @Test
    fun cancellationDoesNotUnlockOtherCleanupCallbacks() {
        val dragging = mutableStateOf(true)
        val session =
            createRuntimeUiSession {
                evaluateComponentTree {
                    Spacer(
                        Modifier
                            .size(2, 2)
                            .onHover { event ->
                                if (event == PointerHoverEvent.Exit) dragging.value = true
                            }.onCapturedPointerEvent({ dragging.value = false }) { _, _ -> InputResult.Consumed },
                    )
                }
            }
        session.use {
            session.attach()
            session.frame(constraints)
            session.dispatchPointer(PointerEvent.Move(IntOffset.Zero))
            session.dispatchPointer(press)
            assertFailsWith<IllegalStateException> { session.resetInputState() }
            assertFalse(dragging.value)
        }
    }
}

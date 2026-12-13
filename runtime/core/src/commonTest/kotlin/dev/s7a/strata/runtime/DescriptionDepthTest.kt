@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.Observe
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.size
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.state.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Exercises preflight depth admission before recursive retained work on both backends.
 */
internal class DescriptionDepthTest {
    private val constraints = Constraints(maxWidth = 50, maxHeight = 50)

    @Test
    fun deepDescriptionsRejectBeforeMutationAndTheAdmittedBoundaryStillRenders() {
        UiTree().use { tree ->
            tree.update(nested(254))
            assertEquals(IntSize(7, 6), tree.measure(constraints))
            tree.layout()
            tree.paint()
            tree.semantics()
            assertFailsWith<IllegalArgumentException> { tree.update(nested(4_096)) }
            val chain = (0 until 256).fold<Int, Modifier>(Modifier) { current, _ -> current.size(2, 3) }
            assertFailsWith<IllegalArgumentException> { tree.update(evaluateComponentTree { Spacer(chain) }) }
            assertEquals(TreeState.Active, tree.state)
            assertEquals(IntSize(7, 6), tree.measure(constraints))
            tree.layout()
        }
    }

    @Test
    fun screenKeepsTheLastGoodDescriptionAndRecoversOnANewRevision() {
        val selected = mutableStateOf(nested(4_096))
        createRuntimeUiSession { selected.value }.use { session ->
            session.attach()
            assertEquals(IntSize.Zero, session.frame(constraints).size)
            selected.value = nested(0)
            assertEquals(IntSize(7, 6), session.frame(constraints).size)
            selected.value = nested(255)
            assertEquals(IntSize(7, 6), session.frame(constraints).size)
            selected.value =
                evaluateComponentTree {
                    Stack {
                        repeat(2) { Spacer(Modifier.size(8, 9), key = ElementKey(1)) }
                    }
                }
            assertEquals(IntSize(7, 6), session.frame(constraints).size)
            selected.value = evaluateComponentTree { Spacer(Modifier.size(8, 9)) }
            assertEquals(IntSize(8, 9), session.frame(constraints).size)
        }
    }

    @Test
    fun deferredChildrenShareTheAncestorBudgetAndCanRecover() {
        var releases = 0
        val source = StateSource { StateSubscription(StateSnapshot(StateRevision(0), Unit)) { releases++ } }
        val over = mutableStateOf(true)
        createRuntimeUiSession {
            evaluateComponentTree {
                Stack {
                    Observe(source) {
                        element(nested(if (over.value) 253 else 1))
                    }
                }
            }
        }.use { session ->
            session.attach()
            assertEquals(IntSize.Zero, session.frame(constraints).size)
            over.value = false
            assertEquals(IntSize(7, 6), session.frame(constraints).size)
            assertTrue(session.frame(constraints).semantics.isEmpty())
        }
        assertEquals(1, releases)
    }

    @Test
    fun rejectedRootCountPreservesObservationAndTheLastCompleteFrame() {
        val count = mutableStateOf(0)
        createRuntimeUiSession {
            evaluateComponentTree {
                repeat(count.value) { Spacer(Modifier.size(6, 5)) }
            }
        }.use { session ->
            session.attach()
            assertEquals(IntSize.Zero, session.frame(constraints).size)
            count.value = 1
            assertEquals(IntSize(6, 5), session.frame(constraints).size)
            count.value = 2
            assertEquals(IntSize(6, 5), session.frame(constraints).size)
            count.value = 1
            assertEquals(IntSize(6, 5), session.frame(constraints).size)
        }
    }

    private fun nested(wrappers: Int): Element {
        var tree = evaluateComponentTree { Spacer(Modifier.size(7, 6)) }
        repeat(wrappers) {
            val child = tree
            tree = evaluateComponentTree { Stack { element(child) } }
        }
        return tree
    }
}

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.VirtualList
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.semantics
import dev.s7a.strata.modifier.size
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Proves bounded window admission and recovery across indexed source revisions.
 */
internal class VirtualListWindowTest {
    @Test
    fun extremeRowProductsAndWindowSizesStayBounded() {
        val state = VirtualListState<Int>()
        val realized = mutableListOf<Int>()
        val count = Int.MAX_VALUE / 10
        UiTree().use { tree ->
            tree.update(
                evaluateComponentTree {
                    VirtualList({ Int.MAX_VALUE }, { it }, { it }, state, rowHeight = 10, indexOfKey = { it }) {
                        realized += it
                        Spacer()
                    }
                },
            )
            tree.measure(Constraints.fixed(20, Int.MAX_VALUE))
            tree.layout()
            assertTrue(realized.isEmpty())
            assertEquals(count * 10, state.scrollState.metrics.contentExtent)
            tree.measure(Constraints.fixed(20, 10))
            tree.layout()
            assertEquals(listOf(0, 1), realized)
            assertFalse(state.jumpToIndex(-1))
            assertFalse(state.jumpToIndex(count))
            assertFalse(state.jumpToKey(Int.MAX_VALUE))
            assertTrue(state.jumpToIndex(count - 1))
            assertTrue(state.tryRefresh())
            tree.measure(Constraints.fixed(20, 10))
            tree.layout()
            assertEquals(listOf(count - 2, count - 1), realized.takeLast(2))
            assertEquals((count - 1) * 10.0, state.scrollState.metrics.offset)
        }
    }

    @Test
    fun invalidRowContentRetainsItsPositionAndOtherRows() {
        val state = VirtualListState<Int>()
        var count = 2
        UiTree().use { tree ->
            tree.update(
                evaluateComponentTree {
                    VirtualList({ 2 }, { it }, { it }, state, IntSize(30, 20), 10) { item ->
                        repeat(if (item == 0) count else 1) {
                            Spacer(Modifier.size(10, 10).semantics(Semantics(label = UiText.Literal("row $item"))))
                        }
                    }
                },
            )
            tree.measure(Constraints.fixed(30, 20))
            tree.layout()
            assertEquals(
                10,
                tree
                    .semantics()
                    .single()
                    .bounds.top,
            )
            count = 1
            state.refresh()
            tree.measure(Constraints.fixed(30, 20))
            tree.layout()
            assertEquals(listOf(0, 10), tree.semantics().map { it.bounds.top })
        }
    }

    @Test
    fun missingOrAmbiguousRowsCannotPartiallyReplaceTheActiveWindow() {
        val state = VirtualListState<Int>()
        val rows = mutableListOf(1, 2, 3)
        var count = -1
        UiTree().use { tree ->
            tree.update(
                evaluateComponentTree {
                    VirtualList({ count }, { rows[it] }, { rows[it] }, state, IntSize(30, 20), 10) {
                        Spacer(Modifier.size(10, 10).semantics(Semantics(label = UiText.Literal("row $it"))))
                    }
                },
            )

            fun labels(): List<UiText?> {
                tree.measure(Constraints.fixed(30, 20))
                tree.layout()
                return tree.semantics().map { it.semantics.label }
            }
            assertTrue(labels().isEmpty())
            count = rows.size
            state.refresh()
            val original = labels()
            assertEquals(UiText.Literal("row 1"), original.first())
            rows[2] = 1
            state.refresh()
            assertTrue(labels().isEmpty())
            rows.removeAt(2)
            state.refresh()
            assertTrue(labels().isEmpty())
            rows.add(3)
            state.refresh()
            assertEquals(original, labels())
            rows.clear()
            assertFalse(state.tryRefresh())
            assertFalse(state.jumpToKey(2))
            count = 0
            assertTrue(state.tryRefresh())
            assertTrue(labels().isEmpty())
        }
    }

    @Test
    fun aStaleResolverCannotJumpOrReanchorToAnUnrelatedRowInsideTheRange() {
        val state = VirtualListState<Int>()
        var stale = false

        fun list() =
            evaluateComponentTree {
                VirtualList({ 20 }, { it }, { it }, state, IntSize(30, 20), 10, indexOfKey = { if (stale) it + 1 else it }) {
                    Spacer()
                }
            }
        UiTree().use { tree ->
            fun frame() {
                tree.measure(Constraints.fixed(30, 20))
                tree.layout()
            }
            tree.update(list())
            frame()
            state.scrollState.scrollTo(55.0)
            frame()
            stale = true
            assertFalse(state.tryRefresh())
            assertFalse(state.jumpToKey(7))
            assertEquals(55.0, state.scrollState.metrics.offset)
            tree.update(list())
            frame()
            assertEquals(55.0, state.scrollState.metrics.offset)
            stale = false
            assertTrue(state.tryRefresh())
            assertTrue(state.jumpToKey(7))
            assertEquals(70.0, state.scrollState.metrics.offset)
        }
    }

    @Test
    fun defaultKeyLookupsOnlyReadTheAdmittedPrefix() {
        for (snapshot in listOf(false, true)) {
            val keys = mutableListOf<Int>()
            val state = VirtualListState<Int>()
            val rowHeight = Int.MAX_VALUE / 2
            val read = { index: Int -> index.also(keys::add) }
            UiTree().use { tree ->
                tree.update(
                    evaluateComponentTree {
                        if (snapshot) {
                            VirtualList(listOf(0, 1, 2, 3), read, state, rowHeight = rowHeight) { Spacer() }
                        } else {
                            VirtualList(Int.MAX_VALUE, { it }, read, state, IntSize(20, 8), rowHeight) { Spacer() }
                        }
                    },
                )
                tree.measure(Constraints.fixed(20, 8))
                tree.layout()
                keys.clear()
                assertFalse(state.jumpToKey(3))
                assertEquals(listOf(0, 1), keys)
                assertTrue(state.jumpToKey(1))
                assertEquals(rowHeight.toDouble(), state.scrollState.metrics.offset)
            }
        }
    }

    @Test
    fun aRowContentBugIsNotADataLookupMiss() {
        UiTree().use { tree ->
            tree.update(
                evaluateComponentTree {
                    VirtualList(1, { it }, { it }, VirtualListState(), rowHeight = 10) {
                        throw IndexOutOfBoundsException("content")
                    }
                },
            )
            val failure = assertFailsWith<IndexOutOfBoundsException> { tree.measure(Constraints.fixed(10, 10)) }
            assertEquals("content", failure.message)
        }
    }
}

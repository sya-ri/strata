package dev.s7a.strata.runtime

import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.node.ChildTransform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Checks the shared projection rules at both coordinate and floating-point precision limits.
 */
internal class TreeProjectionTest {
    @Test
    fun excessSpanPrioritizesVisibleCoordinatesAndPreservesEmptyEdges() {
        val projected = TreeTransform(4.0, DoubleOffset.Zero)
        assertEquals(IntRect(0, 0, Int.MAX_VALUE, 4), projected.enclosing(IntRect(-1, 0, Int.MAX_VALUE - 1, 1)))
        val shifted = TreeTransform(1.0, DoubleOffset(Int.MAX_VALUE.toDouble(), 0.0))
        assertEquals(IntRect(Int.MAX_VALUE, 0, Int.MAX_VALUE, 2), shifted.enclosing(IntSize(2, 2)))
        assertFalse(shifted.contains(IntSize(2, 2), IntOffset(Int.MAX_VALUE, 1)))
    }

    @Test
    fun lostScaleDoesNotTurnIntoAnIdentityHitTarget() {
        for (scale in listOf(Double.MAX_VALUE, Double.MIN_VALUE)) {
            val first = TreeTransform(scale, DoubleOffset.Zero)
            val collapsed = first.descend(IntOffset.Zero, ChildTransform(scale))
            val size = IntSize(10, 10)
            assertFalse(collapsed.contains(size, IntOffset.Zero))
            assertEquals(0, collapsed.enclosing(size).width)
            assertEquals(0f, collapsed.mapFractional(IntRect(1, 1, 2, 2)).width)
            assertEquals(collapsed, collapsed.descend(IntOffset(1, 1), ChildTransform.Identity))
        }
    }
}

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata

import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Checks pending scroll requests before and after the first geometry publication.
 */
internal class ScrollNavigationTest {
    @Test
    fun geometryIsLocalAndTheScrollbarTracksTheLongestLiveRange() {
        val state = ScrollState()
        val shortMoves = mutableListOf<Double>()
        val longMoves = mutableListOf<Double>()
        val short = state.observeViewport { shortMoves.add(it.offset) }
        val long = state.observeViewport { longMoves.add(it.offset) }
        state.updateGeometry(20, 40, short)
        state.updateGeometry(40, 140, long)
        assertEquals(100.0, state.metrics.maximumOffset)
        assertEquals(80.0, state.scrollTo(80.0))
        assertEquals(20.0, state.metricsFor(short).offset)
        assertEquals(20.0, state.scrollBy(2.0, short))
        assertEquals(80.0, state.metricsFor(long).offset)
        assertEquals(listOf(20.0), shortMoves)
        assertEquals(listOf(80.0), longMoves)
        state.updateGeometry(30, 40, short)
        assertEquals(10.0, state.metricsFor(short).offset)
        assertEquals(80.0, state.metrics.offset)
        long.close()
        assertEquals(10.0, state.metrics.offset)
        assertEquals(10.0, state.metrics.maximumOffset)
        assertEquals(listOf(20.0), shortMoves)
        assertFailsWith<IllegalStateException> { state.updateGeometry(20, 70, long) }
        short.close()
    }

    @Test
    fun finiteRelativeRequestsSaturateBeforeMeasurementAndClampOnceAttached() {
        val state = ScrollState()
        val observed = mutableListOf<Double>()
        state.observe { observed.add(it.offset) }.use { origin ->
            assertEquals(0.0, state.scrollBy(-1.0))
            assertEquals(7.0, state.scrollBy(7.0))
            assertEquals(0.0, state.scrollBy(-9.0, origin))
            assertEquals(Double.MAX_VALUE, state.scrollBy(Double.MAX_VALUE))
            assertEquals(Double.MAX_VALUE, state.scrollBy(Double.MAX_VALUE, origin))
            assertEquals(listOf(7.0, Double.MAX_VALUE), observed)
            state.updateGeometry(20, 80, origin)
            assertEquals(60.0, state.metrics.offset)
            assertEquals(60.0, state.scrollBy(Double.MAX_VALUE))
            assertEquals(0.0, state.scrollBy(-Double.MAX_VALUE))
            assertFailsWith<IllegalArgumentException> { state.scrollBy(Double.POSITIVE_INFINITY) }
            assertEquals(0.0, state.metrics.offset)
        }
    }
}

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
    fun theInitialPositionSurvivesTheShorterViewPublishingFirst() {
        for (longFirst in listOf(false, true)) {
            val state = ScrollState(80.0)
            val short = state.observeViewport {}
            val long = state.observeViewport {}
            if (longFirst) state.updateGeometry(40, 140, long)
            state.updateGeometry(20, 40, short)
            if (longFirst.not()) state.updateGeometry(40, 140, long)
            assertEquals(20.0, state.metricsFor(short).offset)
            assertEquals(80.0, state.metricsFor(long).offset)
            assertEquals(80.0, state.metrics.offset)
            short.close()
            long.close()
        }
    }

    @Test
    fun removingTheLastViewportClearsScrollbarGeometryButKeepsThePosition() {
        val state = ScrollState(12.0)
        val ranges = mutableListOf<Double>()
        state.observe { ranges.add(it.maximumOffset) }.use {
            state.observeViewport {}.use { state.updateGeometry(20, 40, it) }
            assertEquals(listOf(20.0, 0.0), ranges)
            assertEquals(12.0, state.metrics.offset)
            assertEquals(0, state.metrics.viewportExtent)
            assertEquals(0, state.metrics.contentExtent)
            assertEquals(42.0, state.scrollBy(30.0))
            state.observeViewport {}.use { state.updateGeometry(20, 80, it) }
            assertEquals(42.0, state.metrics.offset)
        }
    }

    @Test
    fun aNewMovementOrTheEndOfInitialMeasurementRetiresThePendingPosition() {
        val state = ScrollState(80.0)
        val short = state.observeViewport {}
        val long = state.observeViewport {}
        state.updateGeometry(20, 40, short)
        state.scrollTo(12.0)
        state.updateGeometry(40, 140, long)
        assertEquals(12.0, state.metrics.offset)
        long.close()
        short.close()
        state.scrollTo(80.0)
        val first = state.observeViewport {}
        val neverMeasured = state.observeViewport {}
        state.updateGeometry(20, 40, first)
        neverMeasured.close()
        state.updateGeometry(20, 140, first)
        assertEquals(20.0, state.metrics.offset)
        first.close()
    }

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

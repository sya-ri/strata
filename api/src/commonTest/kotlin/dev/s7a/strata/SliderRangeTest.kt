@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata

import dev.s7a.strata.component.SliderState
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Exercises the same finite numeric domain through programmatic writes and track input on both targets.
 */
internal class SliderRangeTest {
    @Test
    fun decimalEndpointsAndSubnormalRangesRemainExact() {
        for (range in listOf(-0.1..0.2, 0.0..Double.MIN_VALUE, -Double.MAX_VALUE..Double.MAX_VALUE)) {
            for (steps in listOf(0, 1, Int.MAX_VALUE)) {
                val state = SliderState(range.endInclusive, range, steps)
                assertEquals(range.endInclusive, state.value)
                assertEquals(1.0, state.fraction)
                state.value = range.start
                assertEquals(range.start, state.value)
                assertEquals(0.0, state.fraction)
                var previous = state.value
                for (index in 0..100) {
                    state.setFraction(index / 100.0)
                    assertTrue(state.value in previous..range.endInclusive)
                    assertTrue(state.fraction in 0.0..1.0)
                    previous = state.value
                }
                assertEquals(range.endInclusive, state.value)
            }
        }
    }

    @Test
    fun wideRangesQuantizeAndNotifyOncePerStop() {
        val state = SliderState(0.0, -Double.MAX_VALUE..Double.MAX_VALUE, steps = 1)
        val changes = mutableListOf<Double>()
        state.observe { changes.add(it) }.use {
            assertEquals(0.5, state.fraction)
            state.setFraction(0.7)
            state.setFraction(0.8)
            state.value = 0.0
            state.setFraction(-1.0)
            assertFailsWith<IllegalArgumentException> { state.setFraction(Double.NaN) }
            assertEquals(-Double.MAX_VALUE, state.value)
        }
        assertEquals(listOf(Double.MAX_VALUE, 0.0, -Double.MAX_VALUE), changes)
    }
}

package dev.s7a.strata.runtime

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Nanosecond samples near the limits must not produce a zero velocity interval.
 */
internal class ScrollGestureClockTest {
    @Test
    fun adjacentSignedSamplesDoNotLosePrecision() {
        assertEquals(1e-9, secondsBetween(Long.MAX_VALUE - 1, Long.MAX_VALUE))
        assertEquals(-1e-9, secondsBetween(Long.MIN_VALUE + 1, Long.MIN_VALUE))
        assertEquals(2e-9, secondsBetween(-1, 1))
        assertEquals(ULong.MAX_VALUE.toDouble() / 1e9, secondsBetween(Long.MIN_VALUE, Long.MAX_VALUE))
    }
}

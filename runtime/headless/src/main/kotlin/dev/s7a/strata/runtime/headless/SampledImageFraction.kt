package dev.s7a.strata.runtime.headless

import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.math.floor

/**
 * Returns the source interpolation fraction for a covered physical pixel on an unclipped destination axis.
 * [scale] is the positive integer density and [start] and [end] are the ordered logical edges.
 *
 * Dividing an absolute center by three before subtracting a translated edge can move a texel tie to its neighbor.
 * Recover an integral physical grid only when both edges round-trip, so even an adjacent Float stays fractional.
 * Coverage remains a separate half-open test on the original coordinates.
 */
@InternalStrataRuntimeApi
@JvmSynthetic
public fun sampledImageFraction(
    physical: Int,
    scale: Int,
    start: Float,
    end: Float,
): Float {
    val center = physical.toFloat() + 0.5f
    // A power-of-two density already scales binary centers exactly.
    if (scale.countOneBits() != 1) {
        val first = start * scale
        val last = end * scale
        val integral = first == floor(first) && last == floor(last)
        if (integral && first / scale == start && last / scale == end) {
            return (center - first) / (last - first)
        }
    }
    return (center / scale - start) / (end - start)
}

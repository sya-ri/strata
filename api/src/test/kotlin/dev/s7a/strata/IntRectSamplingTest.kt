package dev.s7a.strata

import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.toSamplingRectOrNull
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.math.nextDown

/**
 * Exercises image edges beyond single-precision integer accuracy without allocating a large source bitmap.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class IntRectSamplingTest {
    @Test
    fun integerBlitsKeepInexactSourcesAndCollapsedCropsOutOfSampledCommands() {
        val full = IntRect(0, 0, 16_777_219, 1)
        val lastPixel = IntRect(16_777_218, 0, full.right, 1)
        assertNull(full.toSamplingRectOrNull(allowInset = false))
        assertNull(lastPixel.toSamplingRectOrNull(allowInset = false))
        assertNull(lastPixel.toSamplingRectOrNull(allowInset = true))
        assertEquals(FloatRect(0f, 0f, 16_777_218f, 1f), full.toSamplingRectOrNull(allowInset = true))
    }

    @Test
    fun transformedSourcesOnlyRoundInwardOnBothAxes() {
        val region = IntRect(16_777_217, 16_777_217, 16_777_223, 16_777_223)
        val inner = FloatRect(16_777_218f, 16_777_218f, 16_777_222f, 16_777_222f)
        assertEquals(inner, region.toSamplingRectOrNull(allowInset = true))
        val exact = IntRect(16_777_218, 16_777_218, 16_777_222, 16_777_222)
        assertEquals(inner, exact.toSamplingRectOrNull(allowInset = false))
        val negative = IntRect(-16_777_223, 0, -16_777_217, 1)
        assertEquals(FloatRect(-16_777_222f, 0f, -16_777_218f, 1f), negative.toSamplingRectOrNull(allowInset = true))
        val edge = IntRect(0, 0, Int.MAX_VALUE, 1)
        assertNull(edge.toSamplingRectOrNull(allowInset = false))
        assertEquals(Int.MAX_VALUE.toFloat().nextDown(), edge.toSamplingRectOrNull(allowInset = true)?.right)
    }
}

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Checks the texel footprint used by every world texture adapter.
 */
internal class WorldSamplingTest {
    @Test
    fun uploadAddsOnlyOneGuardTexelPerSide() {
        val sampling = WorldSampling(IntSize(52, 20))
        assertEquals(IntSize(54, 22), sampling.size)
        assertEquals(54f, sampling.width)
        assertEquals(22f, sampling.height)
        assertEquals(4752, sampling.size.width * sampling.size.height * Int.SIZE_BYTES)
    }

    @Test
    fun transparentGuardPreservesTheNearestColorWithoutShiftingContent() {
        val sampling = WorldSampling(IntSize(2, 2))
        val pixels = intArrayOf(0xFFEEDDCC.toInt(), 0x88445566.toInt(), 0xFF112233.toInt(), 0x7F123456)
        for (y in 0..3) {
            for (x in 0..3) {
                val color = pixels[(y / 2) * 2 + x / 2]
                val expected = if (x in 1..2 && y in 1..2) color else color and 0xFFFFFF
                assertEquals(expected, sampling.texel(pixels, x, y))
            }
        }
    }

    @Test
    fun transparentGapsBorrowColorWithoutFillingOrSpreadingTheStroke() {
        val sampling = WorldSampling(IntSize(3, 1))
        val pixels = intArrayOf(0x1100FF00, 0, 0xCCFF0000.toInt())
        assertEquals(0xFF0000, sampling.texel(pixels, 2, 1))
        assertEquals(0xFF0000, sampling.texel(pixels, 2, 0))
        assertEquals(0, sampling.texel(IntArray(3), 2, 1))
    }

    @Test
    fun aSingleStrokeHasContinuousCoverageAcrossBothEdges() {
        val sampling = WorldSampling(IntSize(1, 3))
        val pixels = intArrayOf(0, -1, 0)

        fun alpha(row: Int): Int = sampling.texel(pixels, 1, row) ushr 24

        assertEquals(listOf(0, 0, 255, 0, 0), (0..4).map(::alpha))
        for (step in 0..16) {
            val t = step / 16f
            val leading = alpha(1) * (1 - t) + alpha(2) * t
            val trailing = alpha(2) * (1 - t) + alpha(3) * t
            assertEquals(255f, leading + trailing)
        }
    }

    @Test
    fun theDeviceLimitIncludesBothPaddingTexels() {
        WorldSampling(IntSize(62, 62)).requireFits(64)
        assertThrows(IllegalArgumentException::class.java) { WorldSampling(IntSize(63, 1)).requireFits(64) }
        assertThrows(IllegalArgumentException::class.java) { WorldSampling(IntSize(1, 63)).requireFits(64) }
    }

    @Test
    fun rejectsOverflowBeforeAllocatingAnImage() {
        assertThrows(ArithmeticException::class.java) { WorldSampling(IntSize(Int.MAX_VALUE, 1)) }
        assertThrows(ArithmeticException::class.java) { WorldSampling(IntSize(46_340, 46_340)) }
    }
}

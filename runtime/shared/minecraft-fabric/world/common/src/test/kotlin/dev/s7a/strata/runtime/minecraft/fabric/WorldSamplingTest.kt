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
    fun transparentGuardPreservesTheLogicalFootprintAndEdgeColor() {
        val sampling = WorldSampling(IntSize(3, 1))
        val pixels = intArrayOf(0xFFEEDDCC.toInt(), 0, 0x88445566.toInt())
        assertEquals(IntSize(8, 4), sampling.size)
        assertEquals(4f, sampling.width)
        assertEquals(2f, sampling.height)
        val expected = listOf(0xEEDDCC, pixels[0], pixels[0], 0xEEDDCC, 0x445566, pixels[2], pixels[2], 0x445566)
        for (y in 0..3) {
            val row = expected.indices.map { x -> sampling.texel(pixels, x, y) }
            assertEquals(if (y in 1..2) expected else expected.map { it and 0xFFFFFF }, row)
        }
    }

    @Test
    fun aSingleStrokeHasAFullCoreAndContinuousCoverageAcrossBothEdges() {
        val sampling = WorldSampling(IntSize(1, 3))
        val pixels = intArrayOf(0, -1, 0)

        fun alpha(row: Int): Int = sampling.texel(pixels, 1, row) ushr 24

        assertEquals(listOf(0, 0, 0, 255, 255, 0, 0, 0), (0..7).map(::alpha))
        for (step in 0..16) {
            val t = step / 16f
            val leading = alpha(2) * (1 - t) + alpha(3) * t
            val trailing = alpha(4) * (1 - t) + alpha(5) * t
            assertEquals(255f, leading + trailing)
        }
    }

    @Test
    fun rejectsOverflowBeforeAllocatingAnImage() {
        assertThrows(ArithmeticException::class.java) { WorldSampling(IntSize(Int.MAX_VALUE, 1)) }
        assertThrows(ArithmeticException::class.java) { WorldSampling(IntSize(32_768, 32_768)) }
    }
}

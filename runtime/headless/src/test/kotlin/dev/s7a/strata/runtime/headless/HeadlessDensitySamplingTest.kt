@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.headless

import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.SampledImageOrientation
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.math.nextDown
import kotlin.math.nextUp

/**
 * Checks absolute center sampling with an integer ratio independent of the renderer's Float arithmetic.
 */
internal class HeadlessDensitySamplingTest {
    private val image = createDrawImage(IntSize(32, 32), IntArray(32 * 32) { 0xFF000000.toInt() or it })
    private val source = FloatRect(0f, 0f, 32f, 32f)

    @Test
    fun equalPhysicalEdgesKeepExactTexelBoundariesAcrossDensitiesAndClips() {
        val clip = IntRect(302, 184, 335, 217)
        val size = IntSize(33, 33)
        for (orientation in SampledImageOrientation.entries) {
            val expected =
                IntArray(size.width * size.height) { index ->
                    val x = clip.left + index % size.width - 296
                    val y = clip.top + index / size.width - 180
                    image.argbAt(texel(x, orientation.flipX), texel(y, orientation.flipY))
                }
            for (density in 1..4) {
                val destination = FloatRect(296f / density, 180f / density, 336f / density, 220f / density)
                val command = DrawCommand.SampledImage(image, source, destination, orientation = orientation)
                val pixels = IntArray(expected.size)
                SampledImageRasterizer.paint(pixels, size, density, command, clip, IntOffset(clip.left, clip.top))
                assertArrayEquals(expected, pixels, "GUI$density $orientation")
            }
        }
    }

    @Test
    fun neighboringFractionalBoundsRemainDistinctEvenWhenTheirScaledFloatsRoundTogether() {
        val left = 296f / 3
        assertEquals(296f, left.nextUp() * 3)
        for ((start, x) in listOf(left.nextDown() to 6, left to 6, left.nextUp() to 5)) {
            val command = DrawCommand.SampledImage(image, source, FloatRect(start, 60f, 112f, 220f / 3))
            val pixels = IntArray(1)
            SampledImageRasterizer.paint(pixels, IntSize(1, 1), 3, command, IntRect(303, 180, 304, 181), IntOffset(303, 180))
            assertEquals(image.argbAt(x, 0), pixels.single(), "left=$start")
        }
    }

    private fun texel(
        offset: Int,
        flipped: Boolean,
    ): Int = (2 * (if (flipped) 39 - offset else offset) + 1) * 32 / 80
}

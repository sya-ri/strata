package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.render.DrawCommand
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Checks pixel parity on a clean frame, invalidation, interrupted upload and retirement.
 */
internal class WorldPanelRasterTest {
    @Test
    fun cameraMotionReusesBoundariesUntilReplacementOrRelease() {
        WorldRasterScratch().use { scratch ->
            val raster = WorldPanelRaster(IntSize(2, 1))
            val commands = listOf(DrawCommand.FillRectangle(IntRect(0, 0, 1, 1), ArgbColor(-1)))
            val first = checkNotNull(raster.present(commands, scratch) {})
            repeat(100) { assertSame(first, raster.present(commands, scratch) { error("Unexpected upload") }) }
            assertNotSame(first, raster.present(emptyList(), scratch) {})
            val second = checkNotNull(raster.present(commands, scratch) {})
            assertNotSame(first, second)
            raster.release()
            assertNotSame(second, raster.present(commands, scratch) {})
        }
    }

    @Test
    fun onlyTheLastSuccessfullyUploadedFrameIsReusable() {
        WorldRasterScratch().use { scratch ->
            val raster = WorldPanelRaster(IntSize(2, 1))
            val commands = listOf(DrawCommand.FillRectangle(IntRect(0, 0, 1, 1), ArgbColor(-1)))
            val frames = mutableListOf<IntArray>()
            repeat(10) { raster.present(commands, scratch) { pixels -> frames.add(pixels.copyOf()) } }
            assertArrayEquals(intArrayOf(-1, 0), frames.single())
            raster.present(emptyList(), scratch) { frames.add(it.copyOf()) }
            assertArrayEquals(intArrayOf(0, 0), frames.last())
            assertThrows(IllegalStateException::class.java) {
                raster.present(commands, scratch) { error("Interrupted upload") }
            }
            raster.present(commands, scratch) { frames.add(it.copyOf()) }
            raster.release()
            raster.present(commands, scratch) { frames.add(it.copyOf()) }
            assertEquals(4, frames.size)
            assertArrayEquals(frames.first(), frames.last())
        }
    }

    @Test
    fun onePassReusesOnlyTheActivePrefixWithoutLeakingPixelsOrStorage() {
        val scratch = WorldRasterScratch()
        val large = IntRect(0, 0, 24, 12)
        val small = IntRect(0, 0, 2, 1)
        val fill = listOf(DrawCommand.FillRectangle(large, ArgbColor(-1)))
        val storage =
            scratch.use {
                val first = it.rasterize(fill, large)
                assertArrayEquals(IntArray(24 * 12) { -1 }, first)
                val second = it.rasterize(emptyList(), small)
                assertSame(first, second)
                assertArrayEquals(intArrayOf(0, 0, -1), second.copyOf(3))
                first
            }
        assertThrows(IllegalStateException::class.java) { scratch.rasterize(fill, large) }
        WorldRasterScratch().use { next ->
            assertNotSame(storage, next.rasterize(fill, small))
        }
    }
}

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
        val raster = WorldPanelRaster(IntSize(2, 1))
        val commands = listOf(DrawCommand.FillRectangle(IntRect(0, 0, 1, 1), ArgbColor(-1)))
        val first = checkNotNull(raster.present(commands) {})
        repeat(100) { assertSame(first, raster.present(commands) { error("Unexpected upload") }) }
        assertNotSame(first, raster.present(emptyList()) {})
        val second = checkNotNull(raster.present(commands) {})
        assertNotSame(first, second)
        raster.release()
        assertNotSame(second, raster.present(commands) {})
    }

    @Test
    fun onlyTheLastSuccessfullyUploadedFrameIsReusable() {
        val raster = WorldPanelRaster(IntSize(2, 1))
        val commands = listOf(DrawCommand.FillRectangle(IntRect(0, 0, 1, 1), ArgbColor(-1)))
        val frames = mutableListOf<IntArray>()
        repeat(10) { raster.present(commands) { pixels -> frames.add(pixels) } }
        assertArrayEquals(intArrayOf(-1, 0), frames.single())
        raster.present(emptyList()) { frames.add(it) }
        assertArrayEquals(intArrayOf(0, 0), frames.last())
        assertThrows(IllegalStateException::class.java) {
            raster.present(commands) { error("Interrupted upload") }
        }
        raster.present(commands) { frames.add(it) }
        raster.release()
        raster.present(commands) { frames.add(it) }
        assertEquals(4, frames.size)
        assertArrayEquals(frames.first(), frames.last())
    }
}

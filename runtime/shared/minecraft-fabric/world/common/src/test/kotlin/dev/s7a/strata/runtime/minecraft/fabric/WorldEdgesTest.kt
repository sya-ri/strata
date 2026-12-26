package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Verifies the partition independently of the native vertex buffer and texture manager.
 */
internal class WorldEdgesTest {
    @Test
    fun solidAndEmptyRegionsDoNotSubdividePerPixel() {
        val size = IntSize(256, 64)
        val pixels = IntArray(size.width * size.height)
        val empty = checkNotNull(WorldEdges.build(size, pixels))
        empty.rectangles { _, _, _, _ -> error("Unexpected transparent geometry") }
        pixels.fill(-1)
        var count = 0
        checkNotNull(WorldEdges.build(size, pixels)).rectangles { _, _, _, _ -> count += 1 }
        assertEquals(9, count)
    }

    @Test
    fun denseAlternatingImagesStayOnTheBoundedSingleQuadPath() {
        val pixels = IntArray(64 * 64) { index -> if ((index + index / 64) % 2 == 0) -1 else 0 }
        assertNull(WorldEdges.build(IntSize(64, 64), pixels))
    }

    @Test
    fun everyVisibleCornerAndRunIsCoveredExactlyOnce() {
        val size = IntSize(3, 3)
        for (mask in 0 until 512) {
            val pixels = IntArray(9) { bit -> if (mask and (1 shl bit) != 0) -1 else 0 }
            val edges = checkNotNull(WorldEdges.build(size, pixels))
            // Even coordinates are edge centers, odd coordinates are pixel centers.
            val coverage = IntArray(49)
            edges.rectangles { left, top, right, bottom ->
                val xs = span(left, right)
                val ys = span(top, bottom)
                for (y in ys) {
                    for (x in xs) coverage[7 * y + x] += 1
                }
            }
            for (y in 0..6) {
                for (x in 0..6) {
                    val count = coverage[7 * y + x]
                    check(count <= 1)
                    if (touchesInk(x, y, pixels)) assertEquals(1, count)
                }
            }
        }
    }

    private fun span(
        start: Int,
        end: Int,
    ): IntRange = if (start == end) (2 * start)..(2 * start) else (2 * start + 1) until (2 * end)

    private fun touchesInk(
        x: Int,
        y: Int,
        pixels: IntArray,
    ): Boolean {
        for (row in maxOf(0, (y - 1) / 2)..minOf(2, y / 2)) {
            for (column in maxOf(0, (x - 1) / 2)..minOf(2, x / 2)) {
                if (pixels[row * 3 + column] != 0) return true
            }
        }
        return false
    }
}

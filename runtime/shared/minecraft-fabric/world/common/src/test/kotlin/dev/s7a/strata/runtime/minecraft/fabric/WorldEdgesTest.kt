package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.BitSet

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
    fun repeatedRowsOnlyStretchVerticalCoordinates() {
        val width = 1024
        val bands = IntArray(width * 4)
        bands.fill(-1, 8, 25)
        bands.fill(-1, 2 * width + 12, 3 * width)
        bands.fill(-1, 3 * width + 12, 4 * width)
        bands[bands.lastIndex] = -2
        val rows = intArrayOf(0, 1, 380, 511, 512)
        // The scratch buffer can extend past the logical raster.
        val pixels = IntArray(width * (rows.last() + 1)) { -3 }
        for (band in 0 until rows.lastIndex) {
            for (y in rows[band] until rows[band + 1]) {
                bands.copyInto(pixels, y * width, band * width, (band + 1) * width)
            }
        }

        val short = checkNotNull(WorldEdges.build(IntSize(width, rows.lastIndex), bands))
        val tall = checkNotNull(WorldEdges.build(IntSize(width, rows.last()), pixels))
        val expected = mutableListOf<IntRect>()
        short.rectangles { left, top, right, bottom -> expected += IntRect(left, rows[top], right, rows[bottom]) }
        val actual = mutableListOf<IntRect>()
        tall.rectangles { left, top, right, bottom -> actual += IntRect(left, top, right, bottom) }
        assertEquals(expected, actual)

        // Retained horizontal storage must not grow with the height of a repeated band.
        val cuts = WorldEdges::class.java.getDeclaredField("cuts").apply { isAccessible = true }
        assertEquals((cuts.get(short) as BitSet).size(), (cuts.get(tall) as BitSet).size())
    }

    @Test
    fun transitionsMergeAdjacentColorsAndSharedCutsInOrder() {
        val width = 68
        val pixels = IntArray(2 * width)
        pixels[62] = -1
        pixels[63] = -2
        pixels.fill(-1, width + 63, width + 65)
        pixels[width + 67] = -1
        val edges = checkNotNull(WorldEdges.build(IntSize(width, 2), pixels))
        val corners = mutableListOf<Int>()
        edges.rectangles { left, top, right, bottom ->
            if (top == 1 && bottom == 1 && left == right) corners += left
        }
        assertEquals(listOf(62, 63, 64, 65, 67, 68), corners)
    }

    @Test
    fun theLastCutFitsExactlyAtTheRightEdge() {
        val width = 1024
        val pixels = IntArray(width * 3) { if (it % 2 == 0) 0 else -1 }
        val edges = checkNotNull(WorldEdges.build(IntSize(width, 3), pixels))
        var count = 0
        edges.rectangles { _, _, _, _ -> count += 1 }
        assertEquals(3 * (2 * width - 1), count)

        pixels[0] = -2
        assertNull(WorldEdges.build(IntSize(width, 1), pixels))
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

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import java.util.Arrays
import java.util.BitSet

/**
 * Immutable boundaries of equal-color runs in one logical raster, including its transparent surround.
 * [rows] keeps the original y coordinates. [cuts] stores one stride per changed row, in the same order.
 * Consecutive identical rows share one set of horizontal cuts. No colors or image references survive upload.
 */
internal class WorldEdges private constructor(
    private val stride: Int,
    private val rows: BitSet,
    private val cuts: BitSet,
) {
    /**
     * Emits integer run boundaries. Equal endpoints denote the transition centered at that boundary.
     * A transition between rows needs the union of both rows' cuts to preserve corners.
     */
    inline fun rectangles(emit: (Int, Int, Int, Int) -> Unit) {
        var previous = -1
        var cutOffset = 0
        var row = rows.nextSetBit(0)
        while (0 <= row) {
            if (0 <= previous) {
                spans(cutOffset - stride) { left, right -> emit(left, previous, right, row) }
            }
            spans(cutOffset - stride, cutOffset) { left, right -> emit(left, row, right, row) }
            cutOffset += stride
            previous = row
            row = rows.nextSetBit(row + 1)
        }
    }

    private inline fun spans(
        first: Int,
        second: Int = -1,
        emit: (Int, Int) -> Unit,
    ) {
        var left = -1
        var firstCut = nextCut(first, 0)
        var secondCut = nextCut(second, 0)
        while (firstCut < stride || secondCut < stride) {
            val right = minOf(firstCut, secondCut)
            if (0 <= left) emit(left, right)
            emit(right, right)
            left = right
            if (firstCut == right) firstCut = nextCut(first, right + 1)
            if (secondCut == right) secondCut = nextCut(second, right + 1)
        }
    }

    private fun nextCut(
        offset: Int,
        start: Int,
    ): Int {
        if (offset < 0) return stride
        val bit = cuts.nextSetBit(offset + start)
        return if (bit < 0) stride else bit - offset
    }

    /**
     * Derives bounded edge maps from freshly rasterized panels.
     */
    companion object {
        // Each cut contributes at most two rectangles in its own row and each adjacent transition.
        private const val MAX_CUTS = 1024

        /**
         * Builds at most one bit per horizontal boundary plus one per row.
         * Dense images fall back to the original filtered quad to bound vertex traffic.
         */
        fun build(
            size: IntSize,
            pixels: IntArray,
        ): WorldEdges? {
            val stride = size.width + 1
            val rows = BitSet()
            val cuts = BitSet()
            var count = 0
            var cutOffset = 0
            val end = size.width * size.height
            var y = 0
            while (y < size.height) {
                val offset = y * size.width
                rows.set(y)
                var x = 0
                var previous = 0
                while (x < stride) {
                    val firstCut = x
                    while (x < stride) {
                        val color = if (x < size.width) pixels[offset + x] else 0
                        if (color == previous) break
                        count += 1
                        if (MAX_CUTS < count) return null
                        previous = color
                        x += 1
                    }
                    if (firstCut < x) cuts.set(cutOffset + firstCut, cutOffset + x)
                    // The first matching pixel and all its equal neighbors have no boundary.
                    x += 1
                    while (x < size.width && pixels[offset + x] == previous) x += 1
                }
                cutOffset += stride
                // Comparing the raster with itself one row apart skips a whole band of identical rows.
                val mismatch = Arrays.mismatch(pixels, offset, end - size.width, pixels, offset + size.width, end)
                if (mismatch < 0) break
                y += 1 + mismatch / size.width
            }
            rows.set(size.height)
            return WorldEdges(stride, rows, cuts)
        }
    }
}

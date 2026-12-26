package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import java.util.Arrays
import java.util.BitSet

/**
 * Immutable boundaries of equal-color runs in one logical raster, including its transparent surround.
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
        var row = rows.nextSetBit(0)
        while (0 <= row) {
            if (0 <= previous) {
                spans(previous, previous) { left, right -> emit(left, previous, right, row) }
            }
            spans(previous, row) { left, right -> emit(left, row, right, row) }
            previous = row
            row = rows.nextSetBit(row + 1)
        }
    }

    private inline fun spans(
        first: Int,
        second: Int,
        emit: (Int, Int) -> Unit,
    ) {
        var left = -1
        var right = minOf(next(first, 0), next(second, 0))
        while (right < stride) {
            if (0 <= left) emit(left, right)
            emit(right, right)
            left = right
            right = minOf(next(first, left + 1), next(second, left + 1))
        }
    }

    private fun next(
        row: Int,
        start: Int,
    ): Int {
        if (row < 0) return stride
        val offset = row * stride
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
            for (y in 0 until size.height) {
                val offset = y * size.width
                if (0 < y && Arrays.equals(pixels, offset - size.width, offset, pixels, offset, offset + size.width)) continue
                rows.set(y)
                var previous = 0
                for (x in 0..size.width) {
                    val color = if (x < size.width) pixels[offset + x] else 0
                    if (previous != color) {
                        count += 1
                        if (MAX_CUTS < count) return null
                        cuts.set(y * stride + x)
                        previous = color
                    }
                }
            }
            rows.set(size.height)
            return WorldEdges(stride, rows, cuts)
        }
    }
}

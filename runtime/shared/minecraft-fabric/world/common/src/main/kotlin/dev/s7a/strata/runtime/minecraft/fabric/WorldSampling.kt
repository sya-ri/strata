package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import kotlin.math.hypot

/**
 * Keep one texel per logical pixel. A transparent texel around the content allows the
 * linear sampler to cover the outer silhouette without shifting the anchor.
 */
internal class WorldSampling(
    val viewport: IntSize,
) {
    val size = IntSize(Math.addExact(viewport.width, 2), Math.addExact(viewport.height, 2))
    val width = size.width.toFloat()
    val height = size.height.toFloat()
    val radius = hypot(width, height) * 0.5f

    init {
        Math.multiplyExact(size.width, size.height)
    }

    /**
     * Checks both guard texels against the device limit before the definition or a pixel buffer is acquired.
     */
    fun requireFits(maximum: Int) {
        require(size.width <= maximum && size.height <= maximum) {
            "A world panel including its texture border must fit within $maximum pixels per side."
        }
    }

    /**
     * Reads a straight-alpha texel from the logical raster during upload.
     * The guard extends its nearest edge color. Empty pixels borrow adjacent RGB without
     * changing alpha, preventing dark fringes when interpolated against visible pixels.
     */
    fun texel(
        pixels: IntArray,
        x: Int,
        y: Int,
    ): Int {
        val column = x - 1
        val row = y - 1
        val sourceX = column.coerceIn(0, viewport.width - 1)
        val sourceY = row.coerceIn(0, viewport.height - 1)
        val color = pixels[sourceY * viewport.width + sourceX]
        if (color ushr 24 != 0) {
            return if (column == sourceX && row == sourceY) color else color and 0xFFFFFF
        }
        return adjacentRgb(pixels, column, row)
    }

    private fun adjacentRgb(
        pixels: IntArray,
        column: Int,
        row: Int,
    ): Int {
        var neighbor = 0
        for (dy in maxOf(0, row - 1)..minOf(viewport.height - 1, row + 1)) {
            for (dx in maxOf(0, column - 1)..minOf(viewport.width - 1, column + 1)) {
                val candidate = pixels[dy * viewport.width + dx]
                if (candidate ushr 24 == 255) return candidate and 0xFFFFFF
                if (neighbor ushr 24 < candidate ushr 24) neighbor = candidate
            }
        }
        return neighbor and 0xFFFFFF
    }
}

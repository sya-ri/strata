package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize

/**
 * Two texels per logical pixel keep a solid core in one-pixel strokes under linear filtering.
 * A transparent texel around the content lets the same filter cover the outer silhouette.
 * The expanded quad is centered on the original anchor and its visible content keeps the requested scale.
 */
internal class WorldSampling(
    private val viewport: IntSize,
) {
    val size = IntSize(extent(viewport.width), extent(viewport.height))
    val width = size.width * 0.5f
    val height = size.height * 0.5f

    init {
        Math.multiplyExact(size.width, size.height)
    }

    /**
     * Reads a straight-alpha texel directly from the logical raster during upload.
     * Extend the facing neighbor's RGB into transparent texels so fading edges do not turn black.
     */
    fun texel(
        pixels: IntArray,
        x: Int,
        y: Int,
    ): Int {
        val column = (x - 1) shr 1
        val row = (y - 1) shr 1
        val color = read(pixels, column, row)
        if (color ushr 24 != 0) return color
        val nearX = if (x and 1 == 0) column + 1 else column - 1
        val nearY = if (y and 1 == 0) row + 1 else row - 1
        val horizontal = read(pixels, nearX, row)
        if (horizontal ushr 24 != 0) return horizontal and 0xFFFFFF
        val vertical = read(pixels, column, nearY)
        if (vertical ushr 24 != 0) return vertical and 0xFFFFFF
        return read(pixels, nearX, nearY) and 0xFFFFFF
    }

    private fun read(
        pixels: IntArray,
        column: Int,
        row: Int,
    ): Int = if (column in 0 until viewport.width && row in 0 until viewport.height) pixels[row * viewport.width + column] else 0

    private fun extent(length: Int): Int = Math.addExact(Math.multiplyExact(length, 2), 2)
}

package dev.s7a.strata.component

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.internal.requireUiArgument

/**
 * Describes one immutable resolution level in a tiled raster source.
 *
 * Each source pixel covers a square of [TiledImageLevel.contentUnitsPerPixel] content units.
 * Multiplying that value by [TiledImageLevel.tilePixelSize] gives the content extent of one tile at this level.
 * Sources list levels from finest to coarsest and keep this geometry unchanged within each generation.
 *
 * @property tilePixelSize exact positive pixel extent required from every ready tile at this level.
 * @property contentUnitsPerPixel positive number of content-coordinate units represented by one source pixel on both axes.
 * @throws IllegalArgumentException when a pixel extent or unit scale is not positive.
 * @throws ArithmeticException when a tile's content extent exceeds a [Long].
 */
public data class TiledImageLevel(
    public val tilePixelSize: IntSize,
    public val contentUnitsPerPixel: Long,
) {
    init {
        requireUiArgument(0 < tilePixelSize.width && 0 < tilePixelSize.height, "Tiled image tile dimensions must be positive.")
        requireUiArgument(0 < contentUnitsPerPixel, "Tiled image content units per pixel must be positive.")
        if (Long.MAX_VALUE / contentUnitsPerPixel < maxOf(tilePixelSize.width, tilePixelSize.height).toLong()) {
            throw ArithmeticException("Tile content extent exceeds Long.MAX_VALUE.")
        }
    }
}

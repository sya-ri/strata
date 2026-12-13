@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.PanZoomFit
import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.component.TiledImage
import dev.s7a.strata.component.TiledImageCachePolicy
import dev.s7a.strata.component.TiledImageSource
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.runtime.spi.RuntimeUiFrame
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Constructs portable images and sessions shared by the tile planning and lifecycle tests.
 */
internal abstract class TiledImageFixture {
    /**
     * Builds an unattached viewport on the test owner.
     */
    protected fun session(
        source: TiledImageSource,
        state: PanZoomState,
        size: IntSize,
        cachePolicy: TiledImageCachePolicy,
    ): UiSession =
        UiSession(TestOwnerDispatcher()) {
            evaluateComponentTree {
                TiledImage(source, state, size, fit = PanZoomFit.Contain, cachePolicy = cachePolicy)
            }
        }

    /**
     * Extracts tile samples in paint order.
     */
    protected fun samples(frame: RuntimeUiFrame): List<DrawCommand.SampledImage> = frame.drawCommands.filterIsInstance<DrawCommand.SampledImage>()

    /**
     * Uses a fixed byte budget without overscan.
     */
    protected fun policy(maxEntries: Int): TiledImageCachePolicy = TiledImageCachePolicy(maxEntries = maxEntries, maxBytes = 8_388_608L, overscanTiles = 0)

    /**
     * Builds a solid test tile.
     */
    protected fun image(
        size: IntSize,
        color: Int,
    ): DrawImage = createDrawImage(size, IntArray(Math.multiplyExact(size.width, size.height)) { color })

    /**
     * Assigns distinguishable colors to nearby test coordinates.
     */
    protected fun color(id: TiledImageTileId): Int =
        0xFF000000.toInt() or
            ((id.level + 1) shl 20) or
            ((id.column.toInt() and 0xFF) shl 8) or
            (id.row.toInt() and 0xFF)
}

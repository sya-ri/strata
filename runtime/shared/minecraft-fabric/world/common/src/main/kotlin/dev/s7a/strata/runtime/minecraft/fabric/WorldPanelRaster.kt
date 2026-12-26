@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.headless.rasterizeHeadlessInto
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Tracks one immutable display list and its edge map per fixed-size panel on the render thread.
 * The panel owns the destination texture. Neither temporary pixels nor the upload callback are retained.
 */
internal class WorldPanelRaster(
    viewport: IntSize,
) {
    private val bounds = IntRect(0, 0, viewport.width, viewport.height)
    private var uploaded: List<DrawCommand>? = null
    private var edges: WorldEdges? = null

    /**
     * A newly committed display list can change hover under a stationary crosshair.
     */
    fun changed(commands: List<DrawCommand>): Boolean = uploaded !== commands

    /**
     * Shares the edge map with deferred submissions until their frame ends.
     * Replaces it only on a changed display list, publishing the new identity after a successful upload.
     */
    fun present(
        commands: List<DrawCommand>,
        upload: (IntArray) -> Unit,
    ): WorldEdges? {
        if (changed(commands).not()) return edges
        val pixels = IntArray(Math.multiplyExact(bounds.width, bounds.height))
        rasterizeHeadlessInto(commands, bounds, 1, pixels)
        release()
        val boundaries = WorldEdges.build(bounds.size, pixels)
        upload(pixels)
        edges = boundaries
        uploaded = commands
        return boundaries
    }

    /**
     * Drops all source references before releasing the panel texture.
     */
    fun release() {
        uploaded = null
        edges = null
    }
}

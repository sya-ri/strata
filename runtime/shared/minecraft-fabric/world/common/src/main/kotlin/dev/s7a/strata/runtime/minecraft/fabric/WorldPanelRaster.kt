@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.headless.rasterizeHeadlessInto
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Tracks one immutable display list per fixed-size panel on the render thread.
 * The panel owns the destination texture. Neither temporary pixels nor the upload callback are retained.
 */
internal class WorldPanelRaster(
    viewport: IntSize,
) {
    private val bounds = IntRect(0, 0, viewport.width, viewport.height)
    private var uploaded: List<DrawCommand>? = null

    /**
     * Skips clean frames and publishes the new identity only after a successful synchronous upload.
     */
    fun present(
        commands: List<DrawCommand>,
        upload: (IntArray) -> Unit,
    ) {
        if (uploaded === commands) return
        val pixels = IntArray(Math.multiplyExact(bounds.width, bounds.height))
        rasterizeHeadlessInto(commands, bounds, 1, pixels)
        uploaded = null
        upload(pixels)
        uploaded = commands
    }

    /**
     * Drops all source references before releasing the panel texture.
     */
    fun release() {
        uploaded = null
    }
}

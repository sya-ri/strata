@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.runtime.headless.HeadlessRasterScratch
import dev.s7a.strata.runtime.headless.rasterizeHeadlessInto
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Render-thread storage shared by synchronous uploads in a single world pass.
 * At most the largest changed visible panel and one bounded source-color table are held until close.
 * No submitted quad may retain this storage.
 */
internal class WorldRasterScratch : AutoCloseable {
    private var pixels: IntArray? = null
    private var colors: HeadlessRasterScratch? = null
    private var closed = false

    /**
     * The returned prefix is fully initialized for [bounds] and borrowed only until the next call.
     */
    fun rasterize(
        commands: List<DrawCommand>,
        bounds: IntRect,
    ): IntArray {
        check(closed.not()) { "World raster storage has been released." }
        val scratch = colors ?: HeadlessRasterScratch().also { colors = it }
        val area = Math.multiplyExact(bounds.width, bounds.height)
        val buffer = pixels?.takeIf { area <= it.size } ?: IntArray(area).also { pixels = it }
        rasterizeHeadlessInto(commands, bounds, 1, buffer, scratch)
        return buffer
    }

    override fun close() {
        closed = true
        pixels = null
        colors?.close()
        colors = null
    }
}

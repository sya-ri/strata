@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.runtime.minecraft.MinecraftUiHost
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.level.LightLayer

/**
 * Owner-thread presentation for one fixed extent.
 * Movement, light and orientation are sampled on every draw without invalidating the panel texture.
 */
internal class WorldPanel(
    private val level: ClientLevel,
    anchor: WorldAnchor,
    private val viewport: IntSize,
    var style: WorldDisplayStyle,
    private val host: MinecraftUiHost,
    val slot: Int,
    val target: WorldTarget?,
) : AutoCloseable {
    private val placement = WorldPlacement(anchor)
    private val location = minecraftResourceLocation("strata", "world/panel_$slot")
    private val sampling = WorldSampling(viewport)
    private val texture = WorldTexture(Minecraft.getInstance().textureManager, location, sampling)
    private val raster = WorldPanelRaster(viewport)

    /**
     * A panel belongs to exactly one client world.
     */
    fun valid(current: ClientLevel?): Boolean = current === level && placement.anchor.valid(level)

    /**
     * Replaces only the anchor after checking the new entity against this panel's original level.
     */
    fun relocate(
        next: WorldAnchor,
        durationTicks: Int,
    ) {
        require(next.valid(level)) { "The anchor must belong to the current client level." }
        placement.relocate(next, durationTicks)
    }

    /**
     * Advances the center by one unpaused client tick.
     */
    fun tick() = placement.tick()

    /**
     * Builds a detached submission with no dependency on the mutable entity during vertex emission.
     */
    fun frame(
        view: WorldView,
        time: FrameTime,
    ): WorldQuad {
        val center = placement.sample(view.partialTick)
        val commands = host.frame(viewport, time).drawCommands
        target?.changed = raster.changed(commands)
        val edges = raster.present(commands, texture::upload)
        val client = Minecraft.getInstance()
        val radius = view.edgeRadius(center, style.blocksPerPixel, client.window.height, client.options.fov().get())
        val pos = BlockPos.containing(center)
        return WorldQuad(location, style.seeThrough, light(pos), tint(pos), sampling, view.transform(center, style), edges, radius)
    }

    private fun light(pos: BlockPos): Int {
        if (style.affectedByLight.not() || style.seeThrough) return 0xF000F0
        val block = level.getBrightness(LightLayer.BLOCK, pos)
        val sky = level.getBrightness(LightLayer.SKY, pos)
        return (block shl 4) or (sky shl 20)
    }

    private fun tint(pos: BlockPos): Int {
        if (style.affectedByLight.not() || style.seeThrough.not()) return -1
        // The see-through text shader skips the lightmap. Apply local brightness to vertex color instead.
        val light = level.getMaxLocalRawBrightness(pos) / 15f
        val ambient = level.dimensionType().ambientLight()
        val brightness = light / (4f - 3f * light)
        val channel = ((ambient + (1f - ambient) * brightness) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel * 0x010101)
    }

    override fun close() {
        raster.release()
        FabricMinecraftFailures.runWithCleanup(host::close, texture::close)
    }
}

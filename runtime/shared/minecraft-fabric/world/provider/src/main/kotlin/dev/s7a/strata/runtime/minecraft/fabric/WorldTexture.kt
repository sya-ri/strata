package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.FilterMode
import net.minecraft.client.renderer.texture.ExternalTextureProvider
import net.minecraft.client.renderer.texture.TextureManager
import net.minecraft.client.renderer.texture.TextureResources

/**
 * Owns the GPU resources behind a non-owning external texture provider.
 */
internal class WorldTexture(
    private val textures: TextureManager,
    private val location: MinecraftResourceLocation,
    private val sampling: WorldSampling,
) : AutoCloseable {
    private var texture: TextureResources? = null

    /**
     * Replaces the external image in place, preserving the registered texture handle.
     */
    fun upload(pixels: IntArray) {
        NativeImage(sampling.size.width, sampling.size.height, false).use { image ->
            uploadFabricMinecraftArgbPixels(image, sampling.size) { x, y -> sampling.texel(pixels, x, y) }
            val current = texture
            if (current == null) {
                val sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
                val created = TextureResources.from2dImage({ "Strata world display" }, image, sampler)
                texture = created
                textures.registerProvider(location, ExternalTextureProvider(created))
            } else {
                FabricRenderPasses.upload(RenderSystem.getDevice().createCommandEncoder(), current.texture(), image)
            }
        }
    }

    override fun close() {
        val current = texture ?: return
        texture = null
        FabricMinecraftFailures.runWithCleanup({ textures.release(location) }, current::close)
    }
}

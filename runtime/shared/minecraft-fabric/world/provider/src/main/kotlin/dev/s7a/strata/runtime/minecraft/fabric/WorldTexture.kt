package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import dev.s7a.strata.geometry.IntSize
import net.minecraft.client.renderer.texture.ExternalTextureProvider
import net.minecraft.client.renderer.texture.TextureManager
import net.minecraft.client.renderer.texture.TextureResources

/**
 * Owns the GPU resources behind a non-owning external texture provider.
 */
internal class WorldTexture(
    private val textures: TextureManager,
    private val location: MinecraftResourceLocation,
    private val size: IntSize,
) : AutoCloseable {
    private var texture: TextureResources? = null

    /**
     * Replaces the external image in place, preserving the registered texture handle.
     */
    fun upload(pixels: IntArray) {
        NativeImage(size.width, size.height, false).use { image ->
            uploadFabricMinecraftArgbPixels(image, size) { x, y -> pixels[y * size.width + x] }
            val current = texture
            if (current == null) {
                val created = TextureResources.from2dImage({ "Strata world display" }, image)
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

package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.renderer.texture.TextureManager

/**
 * Owns one texture-manager registration until the last world pass finishes.
 */
internal class WorldTexture(
    private val textures: TextureManager,
    private val location: MinecraftResourceLocation,
    private val sampling: WorldSampling,
) : AutoCloseable {
    private var texture: DynamicTexture? = null

    /**
     * Replaces the complete pixel extent on the render thread.
     */
    fun upload(pixels: IntArray) {
        val target =
            texture ?: createWorldTexture(sampling.size).also { created ->
                runCatching { textures.register(location, created) }
                    .onFailure { failure ->
                        runCatching { created.close() }.exceptionOrNull()?.let { FabricMinecraftFailures.addSuppressed(failure, it) }
                    }.getOrThrow()
                texture = created
            }
        uploadFabricMinecraftArgbPixels(checkNotNull(target.pixels), sampling.size) { x, y -> sampling.texel(pixels, x, y) }
        target.upload()
    }

    override fun close() {
        if (texture != null) textures.release(location)
        texture = null
    }
}

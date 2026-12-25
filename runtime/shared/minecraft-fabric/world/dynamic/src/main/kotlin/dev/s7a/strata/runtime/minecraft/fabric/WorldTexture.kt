package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.renderer.texture.TextureManager

/**
 * Owns one texture-manager registration until the last world pass finishes.
 */
internal class WorldTexture(
    private val textures: TextureManager,
    private val location: MinecraftResourceLocation,
    private val size: IntSize,
) : AutoCloseable {
    private var texture: DynamicTexture? = null

    /**
     * Replaces the complete pixel extent on the render thread.
     */
    fun upload(pixels: IntArray) {
        val target =
            texture ?: createWorldTexture(size).also { created ->
                runCatching { textures.register(location, created) }
                    .onFailure { failure ->
                        runCatching { created.close() }.exceptionOrNull()?.let { FabricMinecraftFailures.addSuppressed(failure, it) }
                    }.getOrThrow()
                texture = created
            }
        uploadFabricMinecraftArgbPixels(checkNotNull(target.pixels), size) { x, y -> pixels[y * size.width + x] }
        target.upload()
    }

    override fun close() {
        if (texture != null) textures.release(location)
        texture = null
    }
}

package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.client.renderer.texture.TextureHandle
import net.minecraft.client.renderer.texture.TextureManager
import net.minecraft.client.renderer.texture.TextureProvider
import net.minecraft.resources.Identifier

/**
 * Owns only the isolated numeric font atlases for one fixture.
 */
internal class NumericTextures : TextureManager(Minecraft.getInstance().resourceManager) {
    private val registered = linkedSetOf<Identifier>()

    override fun <R : TextureProvider.IntermediaryResources, H : TextureHandle> registerProvider(
        id: Identifier,
        texture: TextureProvider<R, H>,
    ) {
        if (id == MissingTextureAtlasSprite.getLocation()) {
            // The superclass registers its own newly allocated missing texture before this subclass's fields exist.
            super.registerProvider(id, texture)
            return
        }
        if (128 <= registered.size || registered.contains(id)) {
            error("Isolated numeric font atlas registration exceeded its bound or reused an identifier.")
        }
        registered.add(id)
        Minecraft.getInstance().textureManager.registerProvider(id, texture)
    }

    override fun release(id: Identifier) {
        check(registered.remove(id)) { "Numeric glyph stitcher released an unowned texture." }
        Minecraft.getInstance().textureManager.release(id)
    }

    /**
     * Observes the positive dimensions of the actual GPU texture objects registered for these FontSets.
     */
    fun atlasSize(): IntSize {
        var width = 0
        var height = 0
        registered.forEach { id ->
            val texture =
                Minecraft
                    .getInstance()
                    .textureManager
                    .getTexture(id)
                    .textureView()
                    .texture()
            width = maxOf(width, texture.getWidth(0))
            height = maxOf(height, texture.getHeight(0))
        }
        check(0 < width && 0 < height) { "Numeric native FontSets allocated no observable atlas." }
        return IntSize(width, height)
    }

    override fun close() {
        val releases = registered.map { id -> AutoCloseable { release(id) } }
        MinecraftNumericFontCleanup.preserving({ MinecraftNumericFontCleanup.closeAll(releases) }) {
            registered.clear()
            super.close()
        }
    }
}

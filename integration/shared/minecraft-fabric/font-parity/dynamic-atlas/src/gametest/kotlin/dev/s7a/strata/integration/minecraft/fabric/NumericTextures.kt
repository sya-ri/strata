package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.client.renderer.texture.TextureManager
import net.minecraft.resources.Identifier

/**
 * Owns only the isolated numeric font atlases for one fixture.
 */
internal class NumericTextures : TextureManager(Minecraft.getInstance().resourceManager) {
    private val registered = linkedMapOf<Identifier, AbstractTexture>()

    override fun register(
        id: Identifier,
        texture: AbstractTexture,
    ) {
        if (id == MissingTextureAtlasSprite.getLocation()) {
            // The superclass registers its own newly allocated missing texture before this subclass's fields exist.
            super.register(id, texture)
            return
        }
        if (128 <= registered.size || registered.containsKey(id)) {
            texture.close()
            error("Isolated numeric font atlas registration exceeded its bound or reused an identifier.")
        }
        registered[id] = texture
        Minecraft.getInstance().textureManager.register(id, texture)
    }

    override fun release(id: Identifier) {
        check(registered.remove(id) != null) { "Numeric glyph stitcher released an unowned texture." }
        Minecraft.getInstance().textureManager.release(id)
    }

    /**
     * Observes the positive dimensions of the actual GPU texture objects registered for these FontSets.
     */
    fun atlasSize(): IntSize {
        var width = 0
        var height = 0
        registered.values.forEach { texture ->
            width = maxOf(width, texture.texture.getWidth(0))
            height = maxOf(height, texture.texture.getHeight(0))
        }
        check(0 < width && 0 < height) { "Numeric native FontSets allocated no observable atlas." }
        return IntSize(width, height)
    }

    override fun close() {
        val releases = registered.keys.map { id -> AutoCloseable { release(id) } }
        MinecraftNumericFontCleanup.preserving({ MinecraftNumericFontCleanup.closeAll(releases) }) {
            registered.clear()
            super.close()
        }
    }
}

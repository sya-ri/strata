package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.ExternalTextureProvider

/**
 * Registers a borrowed attachment whose retirement remains owned by the Canvas generation.
 */
internal fun registerCanvasTexture(
    location: MinecraftResourceLocation,
    texture: FabricTexture,
) {
    Minecraft.getInstance().textureManager.registerProvider(location, ExternalTextureProvider(texture) { _, _ -> })
}

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.render.DrawImage
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture

/**
 * Detaches a live downloaded skin from its native image on the client thread.
 */
internal fun snapshotDownloadedSkin(
    minecraft: Minecraft,
    path: MinecraftResourceLocation,
): DrawImage {
    val texture = minecraft.textureManager.getTexture(path)
    check(texture is DynamicTexture) { "The downloaded player skin is not backed by a dynamic texture." }
    val image = checkNotNull(texture.pixels) { "The downloaded player skin has already been released." }
    return createPlayerSkinSnapshot(image)
}

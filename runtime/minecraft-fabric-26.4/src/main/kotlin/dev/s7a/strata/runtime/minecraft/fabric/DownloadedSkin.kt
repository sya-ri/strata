package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.render.DrawImage
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.TextureHandle

/**
 * Borrows the native handle and keeps normalized pixels only for its registration lifetime.
 */
internal class DownloadedSkin(
    handle: TextureHandle,
    val pixels: DrawImage,
) : TextureHandle by handle

/**
 * Resolves the currently registered skin after the native downloader has closed its image.
 */
internal fun snapshotDownloadedSkin(
    minecraft: Minecraft,
    path: MinecraftResourceLocation,
): DrawImage {
    val texture = minecraft.textureManager.getTexture(path)
    check(texture is DownloadedSkin) { "The downloaded skin has no normalized pixels." }
    return texture.pixels
}

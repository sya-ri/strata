package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.renderpearl.api.buffers.GpuBuffer
import com.mojang.renderpearl.api.commands.CommandEncoder
import com.mojang.renderpearl.api.textures.GpuTexture

/**
 * Enqueues a full image upload without taking ownership of the source.
 */
internal fun uploadTestImage(
    encoder: CommandEncoder,
    texture: GpuTexture,
    image: NativeImage,
) {
    encoder.writeToTexture(texture, image)
}

/**
 * Enqueues a base-level readback before the fixture submits its completion fence.
 */
internal fun copyTestTexture(
    encoder: CommandEncoder,
    texture: GpuTexture,
    buffer: GpuBuffer,
) {
    encoder.copyTextureToBuffer(texture, buffer, 0L, {}, 0)
}

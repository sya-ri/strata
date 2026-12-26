package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot

/**
 * Hands one native image to its owner after the selected renderer has produced the captured frame.
 */
internal fun readStandaloneMinecraftFramebuffer(
    minecraft: Minecraft,
    receive: (NativeImage) -> Unit,
) {
    // This extra frame runs between client frames, outside Minecraft's normal bind/unbind pair.
    // Terrain and subsequent entity passes must write to the same depth attachment.
    val target = minecraft.mainRenderTarget
    target.bindWrite(true)
    try {
        minecraft.gameRenderer.render(DeltaTracker.ONE, true)
        receive(Screenshot.takeScreenshot(target))
    } finally {
        target.unbindWrite()
    }
}

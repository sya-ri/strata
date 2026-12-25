package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3

/**
 * Reads angles from the camera that supplied the level render state.
 */
@JvmSynthetic
internal fun worldView(position: Vec3): WorldView {
    val client = Minecraft.getInstance()
    val camera = client.gameRenderer.mainCamera
    return WorldView(position, camera.yRot(), camera.xRot(), camera.partialTickTime)
}

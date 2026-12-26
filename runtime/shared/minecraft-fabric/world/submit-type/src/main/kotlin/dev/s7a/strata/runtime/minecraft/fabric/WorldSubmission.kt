package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.world.phys.Vec3

/**
 * Samples both camera angles from the game renderer owning this pass.
 */
@JvmSynthetic
internal fun worldView(position: Vec3): WorldView {
    val client = Minecraft.getInstance()
    val camera = client.gameRenderer.mainCamera
    val time = (client.gameRenderer as WorldRenderClock).strataWorldTime(camera)
    return WorldView(position, camera.yRot, camera.xRot, time)
}

/**
 * Queues the detached quad into the same pass as vanilla display geometry.
 */
@JvmSynthetic
internal fun WorldQuad.submit(
    stack: PoseStack,
    collector: SubmitNodeCollector,
    order: Int,
) {
    if (seeThrough) {
        deferOverlay(stack)
    } else {
        collector.order(order).submitCustomGeometry(stack, RenderType.text(location), ::emit)
    }
}

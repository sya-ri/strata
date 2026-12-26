package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.systems.RenderSystem
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.RenderType

/**
 * Uses the native camera-relative entity buffers before the world renderer flushes them.
 */
@JvmSynthetic
internal fun registerImmediateDisplays() {
    WorldRenderEvents.AFTER_ENTITIES.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val camera = context.camera()
        val view = WorldView(camera.position, camera.yRot, camera.xRot, context.worldPartialTick())
        val stack = checkNotNull(context.matrixStack())
        val projection = WorldProjection(context.projectionMatrix(), RenderSystem.getModelViewMatrix(), stack.last().pose(), Minecraft.getInstance().window.height)
        FabricWorldDisplays.render(view, projection) { quad ->
            if (quad.seeThrough) {
                quad.deferOverlay(stack)
            } else {
                quad.emit(stack.last(), checkNotNull(context.consumers()).getBuffer(RenderType.text(quad.location)))
            }
        }
    }
}

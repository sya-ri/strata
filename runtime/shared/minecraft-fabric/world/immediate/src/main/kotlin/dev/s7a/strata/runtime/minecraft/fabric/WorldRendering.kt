package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents
import net.minecraft.client.renderer.RenderType

/**
 * Uses the native camera-relative entity buffers before the world renderer flushes them.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    WorldRenderEvents.AFTER_ENTITIES.register { context ->
        val camera = context.camera()
        val view = WorldView(camera.position, camera.yRot, camera.xRot, context.worldPartialTick())
        FabricWorldDisplays.render(view) { quad ->
            val type = if (quad.seeThrough) RenderType.textSeeThrough(quad.location) else RenderType.text(quad.location)
            quad.emit(checkNotNull(context.matrixStack()).last(), checkNotNull(context.consumers()).getBuffer(type))
        }
    }
}

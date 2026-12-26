package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents

/**
 * Collects the panel geometry before vanilla drains the entity submission queue.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    WorldRenderEvents.BEFORE_ENTITIES.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val view = worldView(context.worldState().cameraRenderState.pos)
        FabricWorldDisplays.render(view, worldProjection(context.matrices())) { quad ->
            quad.submit(context.matrices(), context.commandQueue())
        }
    }
}

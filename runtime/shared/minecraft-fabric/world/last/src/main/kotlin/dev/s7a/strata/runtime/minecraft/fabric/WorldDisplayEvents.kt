package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents

/**
 * Before the frame graph, LAST runs after weather and the fabulous transparency composite.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    registerImmediateDisplays()
    WorldRenderEvents.LAST.register { FabricWorldDisplays.drawOverlays() }
}

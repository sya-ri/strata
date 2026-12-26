package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents

/**
 * Submits geometry against this level pass's extracted camera, before feature rendering.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    WorldInput.textFocus = WorldTextFocus::setFocused
    LevelRenderEvents.COLLECT_SUBMITS.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val camera = context.levelState().cameraRenderState
        val view = WorldView(camera.pos, camera.yRot, camera.xRot, camera.cameraEntityPartialTicks)
        FabricWorldDisplays.render(view, worldProjection(context.poseStack())) { quad ->
            quad.submit(context.poseStack(), context.submitNodeCollector())
        }
    }
}

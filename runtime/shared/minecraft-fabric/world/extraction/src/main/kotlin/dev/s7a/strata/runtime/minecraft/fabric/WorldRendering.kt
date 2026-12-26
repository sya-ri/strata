package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents

/**
 * These camera snapshots predate cameraEntityPartialTicks.
 * Carry the camera's own interpolation fraction with the level state until geometry submission.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    WorldInput.textFocus = WorldTextFocus::setFocused
    val partialTick = RenderStateDataKey.create<Float>()
    WorldExtractionEvents.END_EXTRACTION.register { context ->
        val camera = context.camera() as WorldCameraClock
        context.levelState().setData(partialTick, camera.strataWorldPartialTick)
    }
    LevelRenderEvents.COLLECT_SUBMITS.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val state = context.levelState()
        val camera = state.cameraRenderState
        val view = WorldView(camera.pos, camera.yRot, camera.xRot, state.getData(partialTick) ?: return@register)
        FabricWorldDisplays.render(view, worldProjection(context.poseStack())) { quad ->
            quad.submit(context.poseStack(), context.submitNodeCollector())
        }
    }
}

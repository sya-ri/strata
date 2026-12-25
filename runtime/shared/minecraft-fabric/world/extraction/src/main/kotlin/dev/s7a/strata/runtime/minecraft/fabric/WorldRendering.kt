package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents

/**
 * These camera snapshots predate cameraEntityPartialTicks.
 * Carry the extraction clock with its own level render state until geometry submission.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    val partialTick = RenderStateDataKey.create<Float>()
    WorldExtractionEvents.END_EXTRACTION.register { context ->
        context.levelState().setData(partialTick, context.camera().getCameraEntityPartialTicks(context.deltaTracker()))
    }
    LevelRenderEvents.COLLECT_SUBMITS.register { context ->
        val state = context.levelState()
        val camera = state.cameraRenderState
        val view = WorldView(camera.pos, camera.yRot, camera.xRot, state.getData(partialTick) ?: return@register)
        FabricWorldDisplays.render(view) { quad ->
            quad.submit(context.poseStack(), context.submitNodeCollector())
        }
    }
}

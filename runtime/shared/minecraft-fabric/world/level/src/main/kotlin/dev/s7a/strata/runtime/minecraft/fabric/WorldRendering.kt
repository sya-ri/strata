package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents

/**
 * Submits geometry against this level pass's extracted camera, before feature rendering.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    WorldTextFocus.install()
    val frame = RenderStateDataKey.create<WorldFrameTime>()
    LevelExtractionEvents.END_EXTRACTION.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val state = context.levelState()
        val tracker = context.deltaTracker()
        val time =
            WorldFrameTime(
                state.cameraRenderState.cameraEntityPartialTicks,
                tracker.getGameTimeDeltaPartialTick(true),
                tracker.getGameTimeDeltaPartialTick(false),
                context.camera().isDetached,
            )
        state.setData(frame, time)
    }
    LevelRenderEvents.COLLECT_SUBMITS.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val state = context.levelState()
        val camera = state.cameraRenderState
        val view = WorldView(camera.pos, camera.yRot, camera.xRot, state.getData(frame) ?: return@register)
        submitWorldDisplays(view, context.poseStack(), context.submitNodeCollector(), worldDepthZeroToOne())
    }
}

package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents

/**
 * These camera snapshots predate cameraEntityPartialTicks.
 * Carry the camera clock and the independent entity clocks with the level state until submission.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    WorldTextFocus.install()
    val frame = RenderStateDataKey.create<WorldFrameTime>()
    WorldExtractionEvents.END_EXTRACTION.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val camera = context.camera() as WorldCameraClock
        val tracker = context.deltaTracker()
        val time =
            WorldFrameTime(
                camera.strataWorldPartialTick,
                tracker.getGameTimeDeltaPartialTick(true),
                tracker.getGameTimeDeltaPartialTick(false),
                context.camera().isDetached,
            )
        context.levelState().setData(frame, time)
    }
    LevelRenderEvents.COLLECT_SUBMITS.register { context ->
        if (FabricWorldDisplays.hasDisplays.not()) return@register
        val state = context.levelState()
        val camera = state.cameraRenderState
        val view = WorldView(camera.pos, camera.yRot, camera.xRot, state.getData(frame) ?: return@register)
        submitWorldDisplays(view, context.poseStack(), context.submitNodeCollector(), worldDepthZeroToOne())
    }
}

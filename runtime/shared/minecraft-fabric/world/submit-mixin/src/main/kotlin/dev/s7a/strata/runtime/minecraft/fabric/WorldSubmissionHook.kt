package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.state.LevelRenderState

/**
 * The client entrypoint installs the callback before the first level, since this Fabric API lacks world events.
 */
internal object WorldSubmissionHook {
    private var renderer: ((WorldView, WorldProjection, (WorldQuad) -> Unit) -> Unit)? = null

    /**
     * Connects the active client registry to the injected submission point.
     */
    fun initialize() {
        renderer = FabricWorldDisplays::render
    }

    /**
     * Called immediately after native entity submissions.
     */
    fun submit(
        stack: PoseStack,
        state: LevelRenderState,
        collector: SubmitNodeCollector,
    ) {
        if (FabricWorldDisplays.hasDisplays.not()) return
        renderer?.invoke(worldView(state.cameraRenderState.pos), worldProjection(stack)) { quad -> quad.submit(stack, collector) }
    }
}

/**
 * Enables the required entity submission hook after client entrypoint initialization.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() {
    WorldSubmissionHook.initialize()
}

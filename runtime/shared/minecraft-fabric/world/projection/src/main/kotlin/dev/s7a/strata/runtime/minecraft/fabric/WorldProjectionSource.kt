package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import org.joml.Matrix4f

/**
 * One render-thread matrix owned by the game renderer and overwritten on each world pass.
 */
internal interface WorldProjectionSource {
    val strataWorldProjection: Matrix4f
}

/**
 * Includes the native model-view stack and the pose used by the submitted geometry exactly once.
 */
@JvmSynthetic
internal fun submitWorldDisplays(
    view: WorldView,
    stack: PoseStack,
    collector: SubmitNodeCollector,
    zeroToOne: Boolean = false,
) {
    val client = Minecraft.getInstance()
    val source = client.gameRenderer as WorldProjectionSource
    val projection = WorldProjection(source.strataWorldProjection, RenderSystem.getModelViewStack(), stack.last().pose(), client.window.height, zeroToOne)
    val layers = WorldLayers(projection.clip)
    FabricWorldDisplays.render(view, projection) { quad ->
        quad.submit(stack, collector, layers.order(quad.transform, quad.sampling))
    }
}

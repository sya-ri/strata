package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.rendertype.RenderTypes

/**
 * Queues the detached quad into the same pass as vanilla display geometry.
 */
@JvmSynthetic
internal fun WorldQuad.submit(
    stack: PoseStack,
    collector: SubmitNodeCollector,
    order: Int,
) {
    if (seeThrough) {
        deferOverlay(stack)
    } else {
        collector.order(order).submitCustomGeometry(stack, RenderTypes.text(location), ::emit)
    }
}

/**
 * Selects the native unlit, depth-independent text pipeline.
 */
@JvmSynthetic
internal fun WorldQuad.throughType() = RenderTypes.textSeeThrough(location)

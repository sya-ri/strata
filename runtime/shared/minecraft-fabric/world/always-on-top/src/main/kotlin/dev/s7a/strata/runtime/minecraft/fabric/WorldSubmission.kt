package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollection
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.client.renderer.rendertype.RenderTypes

/**
 * Use the native post-cloud phase when the level provides its standard collection.
 */
@JvmSynthetic
internal fun WorldQuad.submit(
    stack: PoseStack,
    collector: SubmitNodeCollector,
    order: Int,
) {
    val type = if (seeThrough) RenderTypes.textSeeThrough(location) else RenderTypes.text(location)
    val layer = collector.order(order)
    val phase = if (seeThrough) (layer as? SubmitNodeCollection)?.alwaysOnTopGizmos else null
    if (phase == null) {
        layer.submitCustomGeometry(stack, type, ::emit)
    } else {
        phase.submit(CustomFeatureRenderer.Submit(stack.last().copy(), type, ::emit))
    }
}

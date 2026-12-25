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
) {
    val type = if (seeThrough) RenderTypes.textSeeThrough(location) else RenderTypes.text(location)
    collector.submitCustomGeometry(stack, type, ::emit)
}

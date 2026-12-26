package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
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
internal fun worldProjection(stack: PoseStack): WorldProjection {
    val client = Minecraft.getInstance()
    val source = client.gameRenderer as WorldProjectionSource
    return WorldProjection(source.strataWorldProjection, RenderSystem.getModelViewStack(), stack.last().pose(), client.window.height)
}

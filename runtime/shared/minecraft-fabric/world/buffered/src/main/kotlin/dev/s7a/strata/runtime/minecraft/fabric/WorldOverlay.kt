package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import org.joml.Matrix4f

/**
 * Snapshot the submission pose once. Only the panel's own buffer is flushed in the late pass.
 */
@JvmSynthetic
internal fun WorldQuad.deferOverlay(stack: PoseStack) {
    val pose = Matrix4f(stack.last().pose())
    FabricWorldDisplays.deferOverlay {
        val buffers = Minecraft.getInstance().renderBuffers().bufferSource()
        val type = throughType()
        emit(pose, buffers.getBuffer(type))
        buffers.endBatch(type)
    }
}

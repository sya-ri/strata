package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.VertexConsumer
import org.joml.Matrix4f

/**
 * Writes one vertex in the native text pipeline's position, color, UV and light format.
 */
@JvmSynthetic
internal fun VertexConsumer.worldVertex(
    matrix: Matrix4f,
    x: Float,
    y: Float,
    u: Float,
    v: Float,
    panel: WorldQuad,
) {
    addVertex(matrix, x, -y, 0f).setColor(panel.tint).setUv(u, v).setLight(panel.light)
}

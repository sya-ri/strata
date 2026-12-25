package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.VertexConsumer
import org.joml.Matrix4f

/**
 * Writes one vertex in the native text pipeline's position, color, UV and light format.
 */
@JvmSynthetic
internal fun VertexConsumer.worldVertex(
    matrix: Matrix4f,
    u: Float,
    v: Float,
    tint: Int,
    light: Int,
) {
    vertex(matrix, u - 0.5f, 0.5f - v, 0f)
        .color(tint)
        .uv(u, v)
        .uv2(light)
        .endVertex()
}

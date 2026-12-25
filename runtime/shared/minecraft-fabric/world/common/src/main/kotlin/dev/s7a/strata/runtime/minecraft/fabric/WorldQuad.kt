package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import dev.s7a.strata.geometry.IntSize
import org.joml.Matrix4f

/**
 * A camera-relative textured quad. Native submission may defer the vertex callback until the feature pass.
 */
internal class WorldQuad(
    val location: MinecraftResourceLocation,
    val seeThrough: Boolean,
    private val light: Int,
    private val tint: Int,
    private val viewport: IntSize,
    private val transform: Matrix4f,
) {
    /**
     * Apply the borrowed world pose exactly once and leave the shared stack untouched.
     */
    fun emit(
        pose: PoseStack.Pose,
        vertices: VertexConsumer,
    ) {
        val matrix = Matrix4f(pose.pose()).mul(transform).scale(viewport.width.toFloat(), viewport.height.toFloat(), 1f)
        vertices.worldVertex(matrix, 0f, 0f, tint, light)
        vertices.worldVertex(matrix, 0f, 1f, tint, light)
        vertices.worldVertex(matrix, 1f, 1f, tint, light)
        vertices.worldVertex(matrix, 1f, 0f, tint, light)
    }
}

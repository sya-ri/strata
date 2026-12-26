package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import org.joml.Matrix4f

/**
 * A camera-relative panel. Native submission may defer the vertex callback until the feature pass.
 */
internal class WorldQuad(
    val location: MinecraftResourceLocation,
    val seeThrough: Boolean,
    val light: Int,
    val tint: Int,
    val sampling: WorldSampling,
    val transform: Matrix4f,
    val depth: Float,
    private val edges: WorldEdges?,
    private val radius: Float,
) {
    /**
     * Apply the borrowed world pose exactly once and leave the shared stack untouched.
     */
    fun emit(
        pose: PoseStack.Pose,
        vertices: VertexConsumer,
    ) = emit(Matrix4f(pose.pose()), vertices)

    /**
     * Consumes a private copy of the world pose, including when drawing after cloud compositing.
     */
    fun emit(
        matrix: Matrix4f,
        vertices: VertexConsumer,
    ) {
        matrix.mul(transform).translate(1f - sampling.width * 0.5f, sampling.height * 0.5f - 1f, 0f)
        if (edges == null || 0.5f <= radius) {
            val right = sampling.width - 1f
            val bottom = sampling.height - 1f
            vertices.worldVertex(matrix, -1f, -1f, 0f, 0f, this)
            vertices.worldVertex(matrix, -1f, bottom, 0f, 1f, this)
            vertices.worldVertex(matrix, right, bottom, 1f, 1f, this)
            vertices.worldVertex(matrix, right, -1f, 1f, 0f, this)
            return
        }
        // The UVs always address texel centers. Only the span over which the GPU blends them changes.
        edges.rectangles { left, top, right, bottom ->
            val dx = if (left == right) -1f else 1f
            val dy = if (top == bottom) -1f else 1f
            val x0 = left + dx * radius
            val x1 = right - dx * radius
            val y0 = top + dy * radius
            val y1 = bottom - dy * radius
            val u0 = (left + 1f + dx * 0.5f) / sampling.width
            val u1 = (right + 1f - dx * 0.5f) / sampling.width
            val v0 = (top + 1f + dy * 0.5f) / sampling.height
            val v1 = (bottom + 1f - dy * 0.5f) / sampling.height
            vertices.worldVertex(matrix, x0, y0, u0, v0, this)
            vertices.worldVertex(matrix, x0, y1, u0, v1, this)
            vertices.worldVertex(matrix, x1, y1, u1, v1, this)
            vertices.worldVertex(matrix, x1, y0, u1, v0, this)
        }
    }
}

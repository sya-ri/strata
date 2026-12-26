package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f

/**
 * A unit ray in camera-relative world space. The actual quad transform includes both orientation axes and scale.
 */
internal class WorldRay(
    camera: Vec3,
    private val direction: Vec3,
    private val eye: Vec3 = Vec3.ZERO,
    private val near: Double = 0.0,
    private val far: Double = Double.POSITIVE_INFINITY,
) {
    val origin: Vec3 = camera.add(eye)

    /**
     * A captured drag needs the true coordinates even after crossing an edge.
     */
    class Hit(
        val position: IntOffset,
        val distance: Double,
        val inside: Boolean,
    )

    /**
     * Intersects the visible front of the unpadded viewport, reversing the renderer's upward local Y axis.
     */
    fun intersect(
        transform: Matrix4f,
        viewport: IntSize,
        range: Double,
    ): Hit? {
        // The panel transform consists only of translation, rotation and uniform scale.
        // Project onto its orthogonal axes directly instead of inverting a matrix for every panel.
        val nx = transform.m20().toDouble()
        val ny = transform.m21().toDouble()
        val nz = transform.m22().toDouble()
        val scaleSquared = nx * nx + ny * ny + nz * nz
        val normal = nx * direction.x + ny * direction.y + nz * direction.z
        // Both native text passes cull back faces. The local positive Z axis points out of the front.
        if (0.0 <= normal || normal * normal <= 1e-12 * scaleSquared) return null
        val dx = transform.m30() - eye.x
        val dy = transform.m31() - eye.y
        val dz = transform.m32() - eye.z
        val distance = (nx * dx + ny * dy + nz * dz) / normal
        if (distance.isFinite().not() || distance <= 0.0) return null
        if (distance < near || minOf(range, far) < distance) return null
        val px = direction.x * distance - dx
        val py = direction.y * distance - dy
        val pz = direction.z * distance - dz
        val x = viewport.width * 0.5 + (px * transform.m00() + py * transform.m01() + pz * transform.m02()) / scaleSquared
        val y = viewport.height * 0.5 - (px * transform.m10() + py * transform.m11() + pz * transform.m12()) / scaleSquared
        val position = mapMinecraftPosition(x, y) ?: return null
        return Hit(position, distance, position.x in 0 until viewport.width && position.y in 0 until viewport.height)
    }

    /**
     * Returns the absolute endpoint used for a terrain visibility query.
     */
    fun point(distance: Double): Vec3 = origin.add(direction.scale(distance))
}

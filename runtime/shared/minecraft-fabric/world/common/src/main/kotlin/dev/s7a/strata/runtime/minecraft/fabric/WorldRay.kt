package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.abs

/**
 * A unit ray in camera-relative world space. The actual quad transform includes all billboard axes and scale.
 */
internal class WorldRay(
    val origin: Vec3,
    private val direction: Vec3,
) {
    /**
     * A captured drag needs the true coordinates even after crossing an edge.
     */
    class Hit(
        val position: IntOffset,
        val distance: Double,
        val inside: Boolean,
    )

    /**
     * Intersects the unpadded logical viewport, reversing the renderer's upward local Y axis.
     */
    fun intersect(
        transform: Matrix4f,
        viewport: IntSize,
        range: Double,
    ): Hit? {
        val inverse = Matrix4f(transform).invertAffine()
        val start = inverse.getTranslation(Vector3f())
        val delta = inverse.transformDirection(Vector3f(direction.x.toFloat(), direction.y.toFloat(), direction.z.toFloat()))
        if (abs(delta.z) <= 0.000001f * delta.length()) return null
        val distance = -start.z.toDouble() / delta.z
        if (distance.isFinite().not() || distance <= 0.0 || range < distance) return null
        val x = viewport.width * 0.5 + start.x + distance * delta.x
        val y = viewport.height * 0.5 - start.y - distance * delta.y
        val position = mapMinecraftPosition(x, y) ?: return null
        return Hit(position, distance, position.x in 0 until viewport.width && position.y in 0 until viewport.height)
    }

    /**
     * Returns the absolute endpoint used for a terrain visibility query.
     */
    fun point(distance: Double): Vec3 = origin.add(direction.scale(distance))
}

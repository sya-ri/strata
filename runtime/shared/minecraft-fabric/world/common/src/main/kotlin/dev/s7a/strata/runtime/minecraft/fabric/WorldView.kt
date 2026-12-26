package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Billboard
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Quaternionf
import kotlin.math.tan

/**
 * Camera snapshot from the current world pass. The native pose already contains the view rotation.
 */
internal class WorldView(
    val camera: Vec3,
    private val yaw: Float,
    private val pitch: Float,
    val partialTick: Float,
) {
    /**
     * Crosshair direction in the same camera snapshot as the rendered quad.
     */
    fun aim(): WorldRay = WorldRay(camera, Vec3.directionFromRotation(pitch, yaw))

    /**
     * Estimates the half-width of a filtered color transition in logical pixels.
     * At four screen pixels per texel or less the original linear sampler covers the full interval.
     * Beyond that, narrow it continuously toward a two-screen-pixel ramp, without snapping the anchor.
     */
    fun edgeRadius(
        center: Vec3,
        blocksPerPixel: Float,
        height: Int,
        fov: Int,
    ): Float {
        val focalLength = height * 0.5 / tan(Math.toRadians(fov * 0.5))
        val footprint = camera.distanceTo(center) / (blocksPerPixel * focalLength)
        return (footprint + 4 * footprint * footprint).toFloat().coerceIn(0.0001f, 0.5f)
    }

    /**
     * Subtract in double precision before crossing the float vertex boundary near the world border.
     */
    fun transform(
        center: Vec3,
        style: WorldDisplayStyle,
    ): Matrix4f {
        val relative = center.subtract(camera)
        val facingYaw =
            when (style.billboard) {
                Billboard.Vertical, Billboard.Center -> yaw - 180f
                Billboard.Fixed, Billboard.Horizontal -> style.yaw
            }
        val facingPitch =
            when (style.billboard) {
                Billboard.Horizontal, Billboard.Center -> -pitch
                Billboard.Fixed, Billboard.Vertical -> style.pitch
            }
        val radians = (Math.PI / 180.0).toFloat()
        val rotation = Quaternionf().rotationYXZ(-facingYaw * radians, facingPitch * radians, 0f)
        return Matrix4f()
            .translation(relative.x.toFloat(), relative.y.toFloat(), relative.z.toFloat())
            .rotate(rotation)
            .scale(style.blocksPerPixel)
    }
}

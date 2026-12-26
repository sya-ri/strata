package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Quaternionf

/**
 * Camera snapshot from the current world pass. The native pose already contains the view rotation.
 */
internal class WorldView(
    val camera: Vec3,
    private val yaw: Float,
    private val pitch: Float,
    val time: WorldFrameTime,
) {
    /**
     * Subtract in double precision before crossing the float vertex boundary near the world border.
     */
    fun transform(
        center: Vec3,
        style: WorldDisplayStyle,
    ): Matrix4f {
        val facingYaw = style.yaw.resolve(yaw - 180f)
        val facingPitch = style.pitch.resolve(-pitch)
        val radians = (Math.PI / 180.0).toFloat()
        val rotation = Quaternionf().rotationYXZ(-facingYaw * radians, facingPitch * radians, 0f)
        return Matrix4f()
            .translation((center.x - camera.x).toFloat(), (center.y - camera.y).toFloat(), (center.z - camera.z).toFloat())
            .rotate(rotation)
            .scale(style.blocksPerPixel)
    }

    private fun Angle.resolve(cameraFacingDegrees: Float): Float =
        when (this) {
            is Angle.Fixed -> degrees
            Angle.FollowCamera -> cameraFacingDegrees
        }
}

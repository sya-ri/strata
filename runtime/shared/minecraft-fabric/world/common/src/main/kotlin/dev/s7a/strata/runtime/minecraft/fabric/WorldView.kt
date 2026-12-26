package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Billboard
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
            .translation((center.x - camera.x).toFloat(), (center.y - camera.y).toFloat(), (center.z - camera.z).toFloat())
            .rotate(rotation)
            .scale(style.blocksPerPixel)
    }
}

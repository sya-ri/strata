package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies that crosshair coordinates invert the actual world transform, independent of camera distance.
 */
internal class WorldRayTest {
    private val viewport = IntSize(80, 20)
    private val forward = WorldRay(Vec3.ZERO, Vec3(0.0, 0.0, -1.0))

    @Test
    fun logicalBoundsExcludePaddingAndKeepCoordinatesForCapturedDrags() {
        fun hit(
            x: Float,
            y: Float,
        ): WorldRay.Hit {
            val matrix = Matrix4f().translation(40f - x, y - 10f, -5f)
            return checkNotNull(forward.intersect(matrix, viewport, 5.0))
        }
        assertEquals(IntOffset(0, 0), hit(0f, 0f).position)
        assertTrue(hit(79.99f, 19.99f).inside)
        assertFalse(hit(80f, 10f).inside)
        assertFalse(hit(20f, 20f).inside)
        assertEquals(IntOffset(-1, 7), hit(-0.1f, 7f).position)
    }

    @Test
    fun rejectsParallelBehindBackFacingAndOutOfReach() {
        assertNull(forward.intersect(Matrix4f().rotationY(1.5707964f), viewport, 4.0))
        assertNull(forward.intersect(Matrix4f().translation(0f, 0f, 2f), viewport, 4.0))
        val back = Matrix4f().translation(0f, 0f, -2f).rotateY(Math.PI.toFloat())
        assertNull(forward.intersect(back, viewport, 4.0))
        assertNull(forward.intersect(Matrix4f().translation(0f, 0f, -5f), viewport, 4.99))
    }

    @Test
    fun invertsEveryAxisCombinationAtTheWorldBorder() {
        val origin = Vec3(29_999_000.0, 65.5, -29_999_000.0)
        val view = WorldView(origin, 31f, -12f, WorldFrameTime(0.3f))
        val fixed = WorldDisplayStyle(0.04f, yaw = Angle.Fixed(170f), pitch = Angle.Fixed(14f))
        val styles =
            listOf(
                fixed,
                fixed.copy(yaw = Angle.FollowCamera),
                fixed.copy(pitch = Angle.FollowCamera),
                fixed.copy(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera),
            )
        for (style in styles) {
            val transform = view.transform(origin.add(-1.0, 2.0, 4.0), style)
            val point = transform.transformPosition(Vector3f(5.5f, 4.5f, 0f))
            val direction = Vec3(point.x.toDouble(), point.y.toDouble(), point.z.toDouble()).normalize()
            val hit = checkNotNull(WorldRay(origin, direction).intersect(transform, viewport, 6.0))
            assertEquals(IntOffset(45, 5), hit.position)
            assertEquals(point.length().toDouble(), hit.distance, 0.00001)
        }
    }
}

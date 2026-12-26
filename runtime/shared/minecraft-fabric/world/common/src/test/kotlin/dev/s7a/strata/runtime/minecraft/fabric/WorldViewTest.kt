package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Checks camera-relative stability at sub-tick intervals and the four display orientation constraints.
 */
internal class WorldViewTest {
    @Test
    fun fixedCenterMovesContinuouslyInCameraSpaceAtEitherWorldBorder() {
        for (border in listOf(-29_999_000.0, 29_999_000.0)) {
            val center = Vec3(border + 0.375, 80.5, border - 0.25)
            val anchor = WorldAnchor(center)
            repeat(257) { index ->
                val t = index / 256f
                val camera = Vec3(border + t, 79.0, border - t)
                val view = WorldView(camera, t * 360f, t * 180f - 90f, WorldFrameTime(t))
                val actual = view.transform(anchor.position(view.time), WorldDisplayStyle()).getTranslation(Vector3f())
                assertEquals(Vector3f(0.375f - t, 1.5f, t - 0.25f), actual)
            }
        }
    }

    @Test
    fun equalCameraAndAnchorMotionPreservesEveryCornerAtFractionalOffsets() {
        val style = WorldDisplayStyle(blocksPerPixel = 0.03125f)
        val offset = Vec3(0.125, 2.125, 4.625)
        val origin = Vec3(29_999_000.0, 40.0, -29_999_000.0)
        repeat(257) { index ->
            val t = index / 256f
            val position = origin.add(t.toDouble(), 0.5 * t, 0.25 * t)
            val view = WorldView(position.add(0.0, 1.625, 0.0), 180f, 0f, WorldFrameTime(t))
            val transform = view.transform(position.add(offset), style)
            assertEquals(Vector3f(-0.875f, 1f, 4.625f), transform.transformPosition(Vector3f(-32f, 16f, 0f)))
            assertEquals(Vector3f(1.125f, 0f, 4.625f), transform.transformPosition(Vector3f(32f, -16f, 0f)))
        }
    }

    @Test
    fun bothAxesDefaultToFixedAndFollowTheCameraIndependently() {
        val view = WorldView(Vec3.ZERO, 90f, 30f, WorldFrameTime(0f))
        val fixed = WorldDisplayStyle(blocksPerPixel = 1f)
        assertEquals(Angle.Fixed(0f), fixed.yaw)
        assertEquals(Angle.Fixed(0f), fixed.pitch)
        val expected =
            mapOf(
                fixed to Vector3f(0f, 0f, 1f),
                fixed.copy(yaw = Angle.FollowCamera) to Vector3f(1f, 0f, 0f),
                fixed.copy(pitch = Angle.FollowCamera) to Vector3f(0f, 0.5f, 0.8660254f),
                fixed.copy(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera) to Vector3f(0.8660254f, 0.5f, 0f),
                fixed.copy(yaw = Angle.FollowCamera, pitch = Angle.Fixed(30f)) to Vector3f(0.8660254f, -0.5f, 0f),
                fixed.copy(yaw = Angle.Fixed(90f), pitch = Angle.FollowCamera) to Vector3f(-0.8660254f, 0.5f, 0f),
            )
        expected.forEach { (style, normal) ->
            val transform = view.transform(Vec3.ZERO, style)
            assertEquals(0f, transform.transformDirection(Vector3f(0f, 0f, 1f)).distance(normal), 0.000001f)
        }
    }

    @Test
    fun invalidGeometryIsRejectedBeforeOpening() {
        assertThrows(IllegalArgumentException::class.java) { WorldDisplayStyle(blocksPerPixel = 0f) }
        assertThrows(IllegalArgumentException::class.java) { Angle.Fixed(Float.POSITIVE_INFINITY) }
        assertThrows(IllegalArgumentException::class.java) { Angle.Fixed(Float.NaN) }
        assertThrows(IllegalArgumentException::class.java) { WorldAnchor(Vec3(Double.NaN, 0.0, 0.0)) }
    }
}

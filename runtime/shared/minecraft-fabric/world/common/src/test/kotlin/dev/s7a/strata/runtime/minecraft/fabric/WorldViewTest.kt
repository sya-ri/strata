package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Billboard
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
    fun transitionsNarrowContinuouslyOnlyUnderMagnification() {
        val view = WorldView(Vec3.ZERO, 0f, 0f, 0f)
        val style = WorldDisplayStyle(blocksPerPixel = 0.03125f)

        fun radius(depth: Double): Float = view.edgeRadius(Vec3(0.0, 0.0, depth), style.blocksPerPixel, 1024, 90)

        assertEquals(0.5f, radius(16.0))
        assertEquals(0.5f, radius(4.0))
        assertEquals(0.5f, radius(3.99999), 0.00001f)
        assertEquals(0.1875f, radius(2.0))
        assertEquals(0.078125f, radius(1.0))
        assertEquals(radius(1.0), view.edgeRadius(Vec3(0.0, 0.0, 2.0), style.blocksPerPixel, 2048, 90))
        assertEquals(radius(1.0), view.edgeRadius(Vec3(0.0, 0.0, 2.0), style.blocksPerPixel * 2, 1024, 90))
    }

    @Test
    fun fixedCenterMovesContinuouslyInCameraSpaceAtEitherWorldBorder() {
        for (border in listOf(-29_999_000.0, 29_999_000.0)) {
            val center = Vec3(border + 0.375, 80.5, border - 0.25)
            val anchor = WorldAnchor(center)
            repeat(257) { index ->
                val t = index / 256f
                val camera = Vec3(border + t, 79.0, border - t)
                val view = WorldView(camera, t * 360f, t * 180f - 90f, t)
                val actual = view.transform(anchor.position(t), WorldDisplayStyle()).getTranslation(Vector3f())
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
            val view = WorldView(position.add(0.0, 1.625, 0.0), 180f, 0f, t)
            val transform = view.transform(position.add(offset), style)
            assertEquals(Vector3f(-0.875f, 1f, 4.625f), transform.transformPosition(Vector3f(-32f, 16f, 0f)))
            assertEquals(Vector3f(1.125f, 0f, 4.625f), transform.transformPosition(Vector3f(32f, -16f, 0f)))
        }
    }

    @Test
    fun billboardTracksOnlyTheSelectedAxes() {
        val view = WorldView(Vec3.ZERO, 90f, 30f, 0f)
        val expected =
            mapOf(
                Billboard.Fixed to Vector3f(0f, 0f, 1f),
                Billboard.Vertical to Vector3f(1f, 0f, 0f),
                Billboard.Horizontal to Vector3f(0f, 0.5f, 0.8660254f),
                Billboard.Center to Vector3f(0.8660254f, 0.5f, 0f),
            )
        expected.forEach { (mode, normal) ->
            val transform = view.transform(Vec3.ZERO, WorldDisplayStyle(billboard = mode, blocksPerPixel = 1f))
            assertEquals(0f, transform.transformDirection(Vector3f(0f, 0f, 1f)).distance(normal), 0.000001f)
        }
    }

    @Test
    fun invalidGeometryIsRejectedBeforeOpening() {
        assertThrows(IllegalArgumentException::class.java) { WorldDisplayStyle(blocksPerPixel = 0f) }
        assertThrows(IllegalArgumentException::class.java) { WorldDisplayStyle(yaw = Float.POSITIVE_INFINITY) }
        assertThrows(IllegalArgumentException::class.java) { WorldAnchor(Vec3(Double.NaN, 0.0, 0.0)) }
    }
}

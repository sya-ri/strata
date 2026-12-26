package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks screen projection, camera-relative hits and conservative visibility under native camera effects.
 */
internal class WorldProjectionTest {
    private val perspective = Matrix4f().perspective(1.5707964f, 1f, 0.05f, 256f)

    @Test
    fun transitionsNarrowContinuouslyOnlyUnderMagnification() {
        val display = WorldProjection(perspective, Matrix4f(), Matrix4f(), 1024)
        val zoomed = WorldProjection(Matrix4f(perspective).scale(2f, 2f, 1f), Matrix4f(), Matrix4f(), 1024)

        fun radius(
            depth: Float,
            projection: WorldProjection = display,
        ): Float = projection.edgeRadius(projection.depth(Matrix4f().translation(0f, 0f, -depth)), 0.03125f)

        assertEquals(0.5f, radius(16f))
        assertEquals(0.5f, radius(4f), 0.00001f)
        assertEquals(0.5f, radius(3.99999f), 0.00001f)
        assertEquals(0.1875f, radius(2f), 0.00001f)
        assertEquals(0.078125f, radius(1f), 0.00001f)
        assertEquals(radius(1f), radius(2f, zoomed))
        assertEquals(radius(1f), display.edgeRadius(display.depth(Matrix4f().translation(1f, 0f, -2f)), 0.0625f))
    }

    @Test
    fun inverseCenterRayFollowsTheSubmittedPoseAndTranslatedEye() {
        val camera = Vec3(29_999_000.25, 72.0, -29_999_000.25)
        for (zeroToOne in listOf(false, true)) {
            val lens = Matrix4f().perspective(1.2f, 1.5f, 0.05f, 1000f, zeroToOne)
            val view = Matrix4f().rotationYXZ(0.3f, -0.42f, 0.08f)
            val pose = Matrix4f().rotateY(-0.14f)
            repeat(25) { sample ->
                val t = (sample - 12) / 100f
                val bob = Matrix4f(lens).translate(t, -t, 0f).rotateZ(t).rotateX(t)
                val projection = WorldProjection(bob, view, pose, 480, zeroToOne)
                val ray = checkNotNull(projection.aim(camera))
                for (distance in listOf(0.2, 1.0, 6.0, 100.0)) {
                    val point = ray.point(distance).subtract(camera)
                    val panel = Matrix4f().translation(point.x.toFloat(), point.y.toFloat(), point.z.toFloat()).scale(0.01f)
                    val hit = checkNotNull(ray.intersect(panel, IntSize(81, 21), distance + 0.01))
                    assertEquals(IntOffset(40, 10), hit.position)
                    val pixel = panel.getTranslation(Vector3f())
                    Matrix4f(bob).mul(view).mul(pose).transformProject(pixel)
                    assertEquals(0f, pixel.x, 0.00005f)
                    assertEquals(0f, pixel.y, 0.00005f)
                }
            }
        }
    }

    @Test
    fun pickingRespectsBothClipPlanesInEitherDepthOrder() {
        val size = IntSize(32, 16)
        for (zeroToOne in listOf(false, true)) {
            for (reversed in listOf(false, true)) {
                val start = if (reversed) 32f else 0.05f
                val end = if (reversed) 0.05f else 32f
                val lens = Matrix4f().perspective(1.2f, 1.5f, start, end, zeroToOne).translate(0f, 0f, 0.02f)
                val projection = WorldProjection(lens, Matrix4f(), Matrix4f(), 480, zeroToOne)
                val ray = checkNotNull(projection.aim(Vec3.ZERO))

                fun hit(distance: Float): WorldRay.Hit? = ray.intersect(Matrix4f().translation(0f, 0f, -distance - 0.02f), size, 40.0)

                assertNull(hit(0.04f))
                assertTrue(checkNotNull(hit(0.06f)).inside)
                assertTrue(checkNotNull(hit(31.9f)).inside)
                assertNull(hit(32.1f))
                assertFalse(projection.visible(Vec3.ZERO, Vec3(0.0, 0.0, -32.12), 0.01f))
                assertTrue(projection.visible(Vec3.ZERO, Vec3(0.0, 0.0, -32.12), 0.25f))
            }
        }
    }

    @Test
    fun translatedEyeDeterminesWhichSideOfATiltedPanelIsVisible() {
        val shifted = WorldProjection(Matrix4f(perspective).translate(0.05f, 0f, 0f), Matrix4f(), Matrix4f(), 480)
        val normal = WorldProjection(perspective, Matrix4f(), Matrix4f(), 480)
        val edge = Matrix4f().translation(-0.025f, 0f, -2f).rotateY(1.5707964f)
        assertTrue(normal.facesCamera(edge))
        assertFalse(shifted.facesCamera(edge))
        assertTrue(shifted.facesCamera(Matrix4f().translation(0f, 0f, -2f)))
        assertFalse(shifted.facesCamera(Matrix4f().translation(0f, 0f, -2f).rotateY(3.1415927f)))
    }

    @Test
    fun singularProjectionCannotSelectAPanel() {
        assertNull(WorldProjection(Matrix4f().zero(), Matrix4f(), Matrix4f(), 480).aim(Vec3.ZERO))
    }

    @Test
    fun visibilityKeepsTheFilteredBorderAndPartialCornersAtTheWorldBorder() {
        val camera = Vec3(29_999_000.75, -65.0, -29_999_000.125)
        val display = WorldProjection(perspective, Matrix4f(), Matrix4f(), 1024)
        assertTrue(display.visible(camera, camera.add(0.0, 0.0, -10.0), 1f))
        assertTrue(display.visible(camera, camera.add(5.25, 0.0, -5.0), 0.5f))
        assertTrue(display.visible(camera, camera.add(0.0, 0.0, 0.1), 1f))
        assertFalse(display.visible(camera, camera.add(7.0, 0.0, -5.0), 0.5f))
        assertFalse(display.visible(camera, camera.add(0.0, 0.0, 5.0), 1f))
        assertFalse(display.visible(camera, camera.add(0.0, 0.0, -300.0), 1f))
    }
}

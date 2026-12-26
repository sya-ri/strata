package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Matrix4fc
import kotlin.math.abs

/**
 * Clip transform for one native world pass. Vertices are already relative to the double-precision camera.
 * Both CPU hit testing and visibility use the transforms that the GPU applies to the same submission.
 */
internal class WorldProjection(
    projection: Matrix4fc,
    modelView: Matrix4fc,
    pose: Matrix4fc,
    screenHeight: Int,
    private val zeroToOne: Boolean = false,
) {
    val clip: Matrix4fc = Matrix4f(projection).mul(modelView).mul(pose)
    private val focalLength = abs(projection.m11()) * (screenHeight * 0.5f)

    /**
     * Reconstructs the perspective eye and center line, including translations from view bob.
     * In homogeneous clip space the eye maps to (0, 0, z, 0). Removing its contribution from the
     * inverse W column yields the forward direction for either depth convention.
     */
    fun aim(camera: Vec3): WorldRay? {
        val inverse = clip.invert(Matrix4f())
        val divisor = inverse.m23().toDouble()
        if (divisor.isFinite().not() || divisor == 0.0) return null
        val eye = Vec3(inverse.m20() / divisor, inverse.m21() / divisor, inverse.m22() / divisor)
        val forward =
            Vec3(
                inverse.m30() - eye.x * inverse.m33(),
                inverse.m31() - eye.y * inverse.m33(),
                inverse.m32() - eye.z * inverse.m33(),
            )
        val length = forward.length()
        if (length.isFinite().not() || length == 0.0) return null
        // The two clip endpoints can swap under reversed depth. A zero reciprocal means an infinite far plane.
        val first = if (zeroToOne) inverse.m33().toDouble() else inverse.m33() - divisor
        val last = inverse.m33() + divisor
        val near = length / maxOf(first, last)
        val farReciprocal = minOf(first, last)
        val far = if (0.0 < farReciprocal) length / farReciprocal else Double.POSITIVE_INFINITY
        return WorldRay(camera, forward.scale(1.0 / length), eye, near, far)
    }

    /**
     * Tests a conservative sphere including the filtered border. A partially visible corner must survive.
     */
    fun visible(
        camera: Vec3,
        center: Vec3,
        radius: Float,
    ): Boolean =
        clip.testSphere(
            (center.x - camera.x).toFloat(),
            (center.y - camera.y).toFloat(),
            (center.z - camera.z).toFloat(),
            radius,
        )

    /**
     * Camera-axis depth for stable back-to-front composition without radial sorting artifacts.
     */
    fun depth(transform: Matrix4f): Float = clip.m03() * transform.m30() + clip.m13() * transform.m31() + clip.m23() * transform.m32() + clip.m33()

    /**
     * Narrows the blend above four screen pixels per texel using projected depth and the actual zoom.
     */
    fun edgeRadius(
        depth: Float,
        blocksPerPixel: Float,
    ): Float {
        val footprint = abs(depth) / (blocksPerPixel * focalLength)
        return (footprint + 4f * footprint * footprint).coerceIn(0.0001f, 0.5f)
    }
}

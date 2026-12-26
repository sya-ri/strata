package dev.s7a.strata.runtime.minecraft.fabric

import org.joml.Matrix4f
import org.joml.Matrix4fc
import org.joml.Vector3f
import kotlin.math.abs

/**
 * Packs consecutive, non-overlapping panels into the same native order during one submission pass.
 * Each new order creates an entire collection of native feature queues, even for one text texture.
 * A conservative union can split a group early but can never reorder overlapping pixels.
 */
internal class WorldLayers(
    private val clip: Matrix4fc,
) {
    private val projected = Matrix4f()
    private val corner = Vector3f()
    private var layer = 0
    private var left = Float.POSITIVE_INFINITY
    private var top = Float.POSITIVE_INFINITY
    private var right = Float.NEGATIVE_INFINITY
    private var bottom = Float.NEGATIVE_INFINITY

    /**
     * Includes the sampling guard. A panel crossing the camera plane needs an isolated order since
     * projecting its unclipped corners cannot bound the visible part.
     */
    fun order(
        transform: Matrix4f,
        sampling: WorldSampling,
    ): Int {
        clip.mul(transform, projected)
        val x = sampling.width * 0.5f
        val y = sampling.height * 0.5f
        val extent = abs(projected.m03()) * x + abs(projected.m13()) * y
        if (projected.m33() <= extent) {
            return include(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        }
        var x0 = Float.POSITIVE_INFINITY
        var y0 = Float.POSITIVE_INFINITY
        var x1 = Float.NEGATIVE_INFINITY
        var y1 = Float.NEGATIVE_INFINITY
        for (i in 0..3) {
            projected.transformProject(if (i and 1 == 0) -x else x, if (i and 2 == 0) -y else y, 0f, corner)
            x0 = minOf(x0, corner.x)
            y0 = minOf(y0, corner.y)
            x1 = maxOf(x1, corner.x)
            y1 = maxOf(y1, corner.y)
        }
        return include(x0, y0, x1, y1)
    }

    private fun include(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
    ): Int {
        val overlapsX = left <= x1 && x0 <= right
        val overlapsY = top <= y1 && y0 <= bottom
        if (left <= right && overlapsX && overlapsY) {
            layer++
            left = x0
            right = x1
            top = y0
            bottom = y1
        } else {
            left = minOf(left, x0)
            right = maxOf(right, x1)
            top = minOf(top, y0)
            bottom = maxOf(bottom, y1)
        }
        return layer
    }
}

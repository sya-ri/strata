package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Tests native order reuse without a loaded game or a GPU.
 */
internal class WorldLayersTest {
    private val clip = Matrix4f().perspective(1.2f, 1.5f, 0.05f, 256f)
    private val sampling = WorldSampling(IntSize(10, 6))

    @Test
    fun disjointPanelsShareAnOrderWhileOverlappingTextureGuardsDoNot() {
        val group = WorldLayers(clip)
        for (index in 0..15) {
            val panel = Matrix4f().translation(index * 0.13f - 1f, 0f, -5f).scale(0.01f)
            assertEquals(0, group.order(panel, sampling))
        }
        val adjacent = Matrix4f().translation(1.06f, 0f, -5f).scale(0.01f)
        assertEquals(1, group.order(adjacent, sampling))
        assertEquals(2, group.order(adjacent, sampling))
    }

    @Test
    fun projectedOverlapAndAnEyePlaneCrossingRequireSeparateOrders() {
        val group = WorldLayers(clip)
        val far = Matrix4f().translation(2f, 0f, -10f).scale(0.01f)
        val near = Matrix4f().translation(1f, 0f, -5f).scale(0.01f)
        val crossing = Matrix4f().translation(-1f, 0f, -0.01f).rotateY(1.2f).scale(0.01f)
        assertEquals(0, group.order(far, sampling))
        assertEquals(1, group.order(near, sampling))
        assertEquals(2, group.order(crossing, sampling))
        assertEquals(3, group.order(far, sampling))
        assertEquals(0, WorldLayers(clip).order(crossing, sampling))
    }
}

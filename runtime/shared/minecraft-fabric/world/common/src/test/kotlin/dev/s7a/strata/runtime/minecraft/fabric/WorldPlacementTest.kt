package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks the motion clock independently of rendering frequency or a loaded level.
 */
internal class WorldPlacementTest {
    @Test
    fun reusedCameraDoesNotRewindEntitiesOrAdvanceFixedMoves() {
        val frame = WorldFrameTime(camera = 0.125f, running = 0.875f, frozen = 1f)
        assertTrue(frame.attached(cameraEntity = true))
        assertFalse(frame.attached(cameraEntity = false))
        val thirdPerson = WorldFrameTime(camera = 0.125f, running = 0.875f, detached = true)
        assertFalse(thirdPerson.attached(cameraEntity = true))
        assertEquals(0.875f, thirdPerson.entityFraction(entityFrozen = false))
        assertEquals(0.875f, frame.entityFraction(entityFrozen = false))
        assertEquals(1f, frame.entityFraction(entityFrozen = true))
        val placement = WorldPlacement(WorldAnchor(Vec3.ZERO))
        placement.relocate(WorldAnchor(Vec3(8.0, 0.0, 0.0)), 1)
        assertEquals(Vec3(1.0, 0.0, 0.0), placement.sample(frame))
        assertEquals(Vec3(1.0, 0.0, 0.0), placement.sample(WorldFrameTime(0.125f, 1f)))
    }

    @Test
    fun fractionalStartAndFinishAreIndependentOfFrameCount() {
        val start = Vec3(29_999_000.125, 64.0, -29_999_000.5)
        val end = start.add(8.0, -4.0, 2.0)
        val placement = WorldPlacement(WorldAnchor(start))
        placement.sample(WorldFrameTime(0.75f))
        placement.relocate(WorldAnchor(end), 2)
        assertEquals(start, placement.sample(WorldFrameTime(0.75f)))
        placement.tick()
        assertEquals(start.add(1.0, -0.5, 0.25), placement.sample(WorldFrameTime(0f)))
        repeat(30) { assertEquals(start.add(4.0, -2.0, 1.0), placement.sample(WorldFrameTime(0.75f))) }
        assertEquals(start.add(4.0, -2.0, 1.0), placement.sample(WorldFrameTime(0.5f)))
        placement.tick()
        assertEquals(start.add(7.0, -3.5, 1.75), placement.sample(WorldFrameTime(0.5f)))
        assertSame(end, placement.sample(WorldFrameTime(0.75f)))
        placement.tick()
        assertSame(end, placement.sample(WorldFrameTime(0f)))
    }

    @Test
    fun retargetingUsesTheInterpolatedCenterAndInvalidDurationsPreserveIt() {
        val placement = WorldPlacement(WorldAnchor(Vec3.ZERO))
        placement.relocate(WorldAnchor(Vec3(8.0, 0.0, 0.0)), 4)
        placement.tick()
        val current = Vec3(3.0, 0.0, 0.0)
        assertEquals(current, placement.sample(WorldFrameTime(0.5f)))
        val end = Vec3(-5.0, 2.0, 0.0)
        placement.relocate(WorldAnchor(end), 2)
        assertEquals(current, placement.sample(WorldFrameTime(0.5f)))
        assertThrows(IllegalArgumentException::class.java) { placement.relocate(WorldAnchor(Vec3.ZERO), -1) }
        placement.tick()
        assertEquals(Vec3(-1.0, 1.0, 0.0), placement.sample(WorldFrameTime(0.5f)))
        placement.tick()
        assertSame(end, placement.sample(WorldFrameTime(0.5f)))
    }

    @Test
    fun skippedFramesAndImmediateMovesDoNotLeavePendingMotion() {
        val placement = WorldPlacement(WorldAnchor(Vec3.ZERO))
        val end = Vec3(7.0, 10.0, 1.0)
        placement.relocate(WorldAnchor(end), 20)
        repeat(24) { placement.tick() }
        assertSame(end, placement.sample(WorldFrameTime(0f)))
        placement.relocate(WorldAnchor(Vec3.ZERO), 1)
        assertEquals(end.scale(0.5), placement.sample(WorldFrameTime(0.5f)))
        placement.relocate(WorldAnchor(end), 0)
        repeat(3) {
            placement.tick()
            assertSame(end, placement.sample(WorldFrameTime(0.25f)))
        }
    }
}

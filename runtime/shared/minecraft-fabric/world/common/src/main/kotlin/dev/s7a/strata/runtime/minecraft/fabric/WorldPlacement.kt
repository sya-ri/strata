package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.world.phys.Vec3

/**
 * Client-thread motion for one panel. The destination becomes the owner immediately.
 * A move retains only its starting point, never the old entity or a chain of earlier moves.
 */
internal class WorldPlacement(
    initial: WorldAnchor,
) {
    var anchor: WorldAnchor = initial
        private set

    private var time = WorldFrameTime.Start
    private var fraction = 0f
    private var move: Move? = null

    /**
     * Replaces the current motion. Only moves to a fixed position request a positive duration.
     */
    fun relocate(
        next: WorldAnchor,
        durationTicks: Int,
    ) {
        require(0 <= durationTicks) { "Movement duration must be non-negative." }
        move = if (durationTicks == 0) null else Move(center(), fraction, durationTicks)
        anchor = next
    }

    /**
     * Advance whole ticks even when rendering skips frames. The next partial tick starts at zero.
     */
    fun tick() {
        time = WorldFrameTime.Start
        fraction = 0f
        val current = move ?: return
        current.ticks++
        if (current.end <= current.ticks) move = null
    }

    /**
     * Fixed moves use the camera clock, even when the previous attachment used another clock.
     * Keep the last sample so detaching between frames starts at the displayed entity position.
     */
    fun sample(frame: WorldFrameTime): Vec3 {
        time = frame
        // Additional passes within a tick can use an earlier fraction. Never rewind a move.
        fraction = if (move == null) frame.camera else maxOf(fraction, frame.camera)
        return center()
    }

    private fun center(): Vec3 {
        val target = anchor.position(time)
        val current = move ?: return target
        val now = current.ticks + fraction.toDouble()
        if (current.end <= now) return target
        val progress = (now - current.start).coerceAtLeast(0.0) / current.duration
        return current.origin.lerp(target, progress)
    }

    private class Move(
        val origin: Vec3,
        val start: Float,
        val duration: Int,
    ) {
        val end = start.toDouble() + duration
        var ticks = 0L
    }
}

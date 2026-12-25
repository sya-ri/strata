package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3

/**
 * One passive panel in a loaded client level. Use the handle on the Minecraft client thread.
 * Changing the anchor or style preserves the UI tree and viewport. Changes apply on the next world frame.
 * Leaving the level or losing the current target closes the panel automatically.
 */
public sealed interface WorldDisplay : AutoCloseable {
    /**
     * The current rendering settings. Replace them with a copy to change individual properties.
     * Updating the style preserves the current anchor and any move in progress.
     * Reading or writing after closure throws [IllegalStateException].
     */
    public var style: WorldDisplayStyle

    /**
     * Detaches from any entity and moves linearly to [position] over [durationTicks] unpaused client ticks.
     * Zero moves immediately. A new move starts at the current interpolated center and replaces the old move.
     * Non-finite coordinates and negative durations are rejected without changing the current motion.
     * Throws [IllegalStateException] after closure.
     */
    public fun moveTo(
        position: Vec3,
        durationTicks: Int = 0,
    )

    /**
     * Cancels any move and tracks [entity] at a world-axis [offset] in blocks. Call again to change the offset or target.
     * The entity must be live in this level. Rejection preserves the current anchor.
     * Throws [IllegalStateException] after closure.
     */
    public fun follow(
        entity: Entity,
        offset: Vec3 = Vec3.ZERO,
    )

    /**
     * Removes the panel. Repeated closes have no effect.
     */
    override fun close()
}

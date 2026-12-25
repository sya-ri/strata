package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3

/**
 * One passive panel in a loaded client level. Use the handle on the Minecraft client thread.
 * Changing the anchor preserves the UI tree, viewport and style. Changes apply on the next world frame.
 * Leaving the level or losing the current target closes the panel automatically.
 */
public sealed interface WorldDisplay : AutoCloseable {
    /**
     * Switches to a fixed world position, detaching from any previous entity.
     * Throws [IllegalStateException] after closure. Invalid coordinates leave the current anchor intact.
     */
    public fun moveTo(position: Vec3)

    /**
     * Tracks [entity] at a world-axis [offset] in blocks. Call again to change the offset or target.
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

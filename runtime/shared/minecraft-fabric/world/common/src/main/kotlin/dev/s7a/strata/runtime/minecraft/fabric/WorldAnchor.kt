package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3

/**
 * A fixed center or a world-axis displacement from a live client entity.
 */
internal class WorldAnchor(
    private val displacement: Vec3,
    private val entity: Entity? = null,
) {
    init {
        require(displacement.x.isFinite() && displacement.y.isFinite() && displacement.z.isFinite())
    }

    /**
     * Checks identity so a reused entity ID cannot inherit an old panel.
     */
    fun valid(level: ClientLevel): Boolean = entity == null || (entity.isRemoved.not() && level.getEntity(entity.id) === entity)

    /**
     * Uses the same previous and current tick positions as the entity renderer.
     */
    fun position(partialTick: Float): Vec3 = entity?.getPosition(partialTick)?.add(displacement) ?: displacement
}

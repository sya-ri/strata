package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.util.Mth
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
     * Camera alignment interpolates from xo/yo/zo, while the entity renderer uses xOld/yOld/zOld.
     * These can differ on corrections and teleports. Apply the offset after interpolation in double precision.
     */
    fun position(time: WorldFrameTime): Vec3 {
        val target = entity ?: return displacement
        if (time.attached(target === Minecraft.getInstance().cameraEntity)) return target.getPosition(time.camera).add(displacement)
        val t = time.entityFraction(target.worldFrozen()).toDouble()
        return Vec3(
            Mth.lerp(t, target.xOld, target.x) + displacement.x,
            Mth.lerp(t, target.yOld, target.y) + displacement.y,
            Mth.lerp(t, target.zOld, target.z) + displacement.z,
        )
    }
}

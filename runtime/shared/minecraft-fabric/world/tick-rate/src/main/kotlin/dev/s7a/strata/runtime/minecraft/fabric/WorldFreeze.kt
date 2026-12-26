package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.world.entity.Entity

/**
 * Uses the same per-entity exemption as native entity rendering during a tick freeze.
 */
@JvmSynthetic
internal fun Entity.worldFrozen(): Boolean = level().tickRateManager().isEntityFrozen(this)

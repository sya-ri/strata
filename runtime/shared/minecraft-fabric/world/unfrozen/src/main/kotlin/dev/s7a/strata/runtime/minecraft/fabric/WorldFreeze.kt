package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.world.entity.Entity

/**
 * All entities advance together on clients that predate tick freezing.
 */
@JvmSynthetic
@Suppress("FunctionOnlyReturningConstant", "UnusedReceiverParameter") // Keep the same per-entity call site as clients with a tick rate manager.
internal fun Entity.worldFrozen(): Boolean = false

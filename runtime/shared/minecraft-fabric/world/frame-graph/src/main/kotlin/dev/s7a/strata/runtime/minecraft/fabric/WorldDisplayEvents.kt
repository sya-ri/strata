package dev.s7a.strata.runtime.minecraft.fabric

/**
 * The frame graph completes after Fabric's LAST callback, so the overlay mixin handles the final draw.
 */
@JvmSynthetic
internal fun initializeWorldDisplays() = registerImmediateDisplays()

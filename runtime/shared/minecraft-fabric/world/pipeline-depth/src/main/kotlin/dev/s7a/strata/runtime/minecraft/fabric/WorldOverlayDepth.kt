package dev.s7a.strata.runtime.minecraft.fabric

/**
 * The native see-through pipeline owns its depth state on the GPU device.
 */
@JvmSynthetic
internal fun FabricWorldDisplays.drawOverlays() = flushOverlays()

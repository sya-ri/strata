package dev.s7a.strata.runtime.minecraft.fabric

/**
 * Interpolation fraction used to compute the current camera pose on clients that omit it from render state.
 */
internal interface WorldCameraClock {
    val strataWorldPartialTick: Float
}

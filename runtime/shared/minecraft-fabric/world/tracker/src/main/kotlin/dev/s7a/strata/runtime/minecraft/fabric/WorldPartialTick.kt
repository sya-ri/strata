package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext

/**
 * Reads the interpolation fraction from the world pass, including paused frames.
 */
@JvmSynthetic
internal fun WorldRenderContext.worldPartialTick(): Float = tickCounter().getGameTimeDeltaPartialTick(false)

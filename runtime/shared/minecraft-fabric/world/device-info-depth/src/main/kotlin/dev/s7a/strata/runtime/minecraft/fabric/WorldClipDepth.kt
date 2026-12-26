package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.systems.RenderSystem

/**
 * Matches the clip-space convention used by the device when building the level projection.
 */
@JvmSynthetic
internal fun worldDepthZeroToOne(): Boolean = RenderSystem.getDevice().deviceInfo.isZZeroToOne

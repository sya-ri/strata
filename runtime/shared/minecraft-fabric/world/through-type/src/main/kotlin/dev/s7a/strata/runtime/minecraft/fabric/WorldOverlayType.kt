package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.renderer.RenderType

/**
 * Selects the native unlit, depth-independent text pipeline.
 */
@JvmSynthetic
internal fun WorldQuad.throughType(): RenderType = RenderType.textSeeThrough(location)

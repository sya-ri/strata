package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import net.minecraft.client.renderer.texture.DynamicTexture

/**
 * Allocates one mutable RGBA texture owned by the panel's texture-manager registration.
 */
@JvmSynthetic
internal fun createWorldTexture(size: IntSize): DynamicTexture = DynamicTexture("Strata world display", size.width, size.height, false)

package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.FilterMode
import dev.s7a.strata.geometry.IntSize
import net.minecraft.client.renderer.texture.DynamicTexture

/**
 * Borrows the game's linear sampler for this world texture only.
 */
@JvmSynthetic
internal fun createWorldTexture(size: IntSize): DynamicTexture =
    object : DynamicTexture("Strata world display", size.width, size.height, false) {
        init {
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
        }
    }

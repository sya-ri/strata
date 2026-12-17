package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.commands.CommandEncoder
import com.mojang.renderpearl.api.commands.RenderPass
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline
import com.mojang.renderpearl.api.textures.GpuTexture
import com.mojang.renderpearl.api.textures.GpuTextureView
import java.util.Optional
import java.util.function.Supplier

/**
 * Matches capture and composition pipelines to their single RGBA attachment.
 */
internal object FabricRenderPasses {
    /**
     * Overwrites every channel without blending.
     */
    val colorTarget = ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL)

    /**
     * Resolves a pipeline for the same attachment configuration used by [begin].
     */
    fun compile(pipeline: FabricPipeline): CompiledRenderPipeline = RenderSystem.getCompiledPipeline(pipeline)

    /**
     * Opens a pass owned by the caller without clearing the destination.
     */
    fun begin(
        encoder: CommandEncoder,
        label: Supplier<String>,
        target: GpuTextureView,
    ): RenderPass = encoder.createRenderPass(label, target, Optional.empty())

    /**
     * Uploads the complete image while the caller owns both resources.
     */
    fun upload(
        encoder: CommandEncoder,
        texture: GpuTexture,
        image: NativeImage,
    ) {
        encoder.writeToTexture(texture, image)
    }
}

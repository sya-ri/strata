package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.UniformType

/**
 * Adds the sampling metadata texture to the native textured GUI pipeline.
 */
internal val samplingPipeline: FabricPipeline =
    FabricPipeline
        .builder(FabricRenderPipelines.GUI_TEXTURED_SNIPPET)
        .withLocation(minecraftResourceLocation("strata", "pipeline/sampled_gui"))
        .withFragmentShader(minecraftResourceLocation("strata", "core/sampled_gui"))
        .withBindGroupLayout(
            BindGroupLayout
                .builder()
                .withUniform("Sampler1", UniformType.COMBINED_IMAGE_SAMPLER)
                .build(),
        ).build()

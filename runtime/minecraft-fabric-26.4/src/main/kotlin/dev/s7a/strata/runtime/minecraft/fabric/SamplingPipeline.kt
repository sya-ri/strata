package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
import com.mojang.renderpearl.api.pipeline.UniformType
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.renderer.BindGroupLayouts
import net.minecraft.client.renderer.pipeline.RenderPipelines
import net.minecraft.client.renderer.pipeline.variant.GuiRenderPipelineVariant

/**
 * Adds the sampling metadata texture to the native textured GUI pipeline.
 */
internal val samplingPipeline: GuiPipeline =
    GuiPipeline.of {
        FabricPipeline
            .builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(GuiRenderPipelineVariant.TEXTURED.colorTargetState())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withVertexShader("core/position_tex_color")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withLocation(minecraftResourceLocation("strata", "pipeline/sampled_gui"))
            .withFragmentShader(minecraftResourceLocation("strata", "core/sampled_gui"))
            .withBindGroupLayout(
                BindGroupLayout
                    .builder()
                    .withUniform("Sampler1", UniformType.COMBINED_IMAGE_SAMPLER)
                    .build(),
            ).build()
    }

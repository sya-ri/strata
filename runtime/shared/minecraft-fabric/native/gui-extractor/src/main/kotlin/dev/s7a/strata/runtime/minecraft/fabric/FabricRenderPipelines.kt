package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.renderer.RenderPipelines

/**
 * Native RenderPipelines used by this adapter generation.
 */
internal typealias FabricRenderPipelines = RenderPipelines

/**
 * Native GUI pipeline for unmodified Canvas pixels.
 */
internal val fabricTexturedPipeline = RenderPipelines.GUI_TEXTURED

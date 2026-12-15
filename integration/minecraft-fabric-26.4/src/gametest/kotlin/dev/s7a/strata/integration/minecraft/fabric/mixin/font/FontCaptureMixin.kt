package dev.s7a.strata.integration.minecraft.fabric.mixin.font

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.pipeline.RenderPassLayout
import net.minecraft.client.gui.render.GuiRenderer
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At

/**
 * Matches the native pass to the float oracle attachment without changing ordinary GUI passes.
 */
@Mixin(GuiRenderer::class)
private abstract class FontCaptureMixin {
    @ModifyExpressionValue(
        method = ["executeDrawRange"],
        at = [At(value = "FIELD", target = "Lnet/minecraft/client/renderer/RenderPassLayouts;COLOR_ONLY:Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;")],
    )
    private fun captureLayout(
        original: RenderPassLayout,
        @Local(argsOnly = true) target: RenderTarget,
    ): RenderPassLayout =
        if (target.colorTexture?.format == GpuFormat.RGBA32_FLOAT) {
            RenderPassLayout.simple("Strata font capture", GpuFormat.RGBA32_FLOAT, 1)
        } else {
            original
        }
}

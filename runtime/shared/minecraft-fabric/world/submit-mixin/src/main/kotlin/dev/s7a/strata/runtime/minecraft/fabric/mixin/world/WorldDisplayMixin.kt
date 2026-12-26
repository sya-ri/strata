package dev.s7a.strata.runtime.minecraft.fabric.mixin.world

import com.mojang.blaze3d.vertex.PoseStack
import dev.s7a.strata.runtime.minecraft.fabric.WorldSubmissionHook
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.state.LevelRenderState
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

/**
 * Supplies the missing world event on the 1.21.9 client only.
 */
@Mixin(LevelRenderer::class)
private class WorldDisplayMixin {
    @Suppress("UnusedPrivateFunction") // Mixin invokes this callback at the native submission boundary.
    @Inject(
        method = ["submitEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/state/LevelRenderState;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V"],
        at = [At("TAIL")],
    )
    private fun strataSubmitDisplays(
        stack: PoseStack,
        state: LevelRenderState,
        collector: SubmitNodeCollector,
        callback: CallbackInfo,
    ) {
        WorldSubmissionHook.submit(stack, state, collector)
    }
}

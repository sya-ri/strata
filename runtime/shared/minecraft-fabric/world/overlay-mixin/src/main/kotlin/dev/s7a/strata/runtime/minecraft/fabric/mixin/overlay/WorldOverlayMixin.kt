package dev.s7a.strata.runtime.minecraft.fabric.mixin.overlay

import dev.s7a.strata.runtime.minecraft.fabric.FabricWorldDisplays
import dev.s7a.strata.runtime.minecraft.fabric.drawOverlays
import net.minecraft.client.renderer.LevelRenderer
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

/**
 * The world model-view is popped immediately after frame-graph execution and target restoration.
 */
@Mixin(LevelRenderer::class)
private class WorldOverlayMixin {
    @Suppress("UnusedPrivateFunction") // Injected into the level renderer by Mixin.
    @Inject(
        method = ["renderLevel"],
        at = [At(value = "INVOKE", target = "Lorg/joml/Matrix4fStack;popMatrix()Lorg/joml/Matrix4fStack;", remap = false)],
    )
    private fun strataDrawWorldOverlays(callback: CallbackInfo) {
        FabricWorldDisplays.drawOverlays()
    }
}

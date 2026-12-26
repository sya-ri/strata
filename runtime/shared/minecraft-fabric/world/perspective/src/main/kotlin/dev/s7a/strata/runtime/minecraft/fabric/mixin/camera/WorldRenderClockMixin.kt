package dev.s7a.strata.runtime.minecraft.fabric.mixin.camera

import dev.s7a.strata.runtime.minecraft.fabric.WorldFrameTime
import dev.s7a.strata.runtime.minecraft.fabric.WorldRenderClock
import net.minecraft.client.Camera
import net.minecraft.client.DeltaTracker
import net.minecraft.client.renderer.GameRenderer
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.Unique
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

/**
 * The submission callback has no delta tracker on these clients.
 * Read both fractions from the pass itself since a secondary render can supply a different tracker.
 */
@Mixin(GameRenderer::class)
private class WorldRenderClockMixin : WorldRenderClock {
    @field:Unique
    private var strataRunningTime = 0f

    @field:Unique
    private var strataFrozenTime = 0f

    @Suppress("UnusedPrivateFunction") // Mixin invokes this at the start of each world pass.
    @Inject(method = ["renderLevel(Lnet/minecraft/client/DeltaTracker;)V"], at = [At("HEAD")])
    private fun strataCaptureTime(
        tracker: DeltaTracker,
        callback: CallbackInfo,
    ) {
        strataRunningTime = tracker.getGameTimeDeltaPartialTick(true)
        strataFrozenTime = tracker.getGameTimeDeltaPartialTick(false)
    }

    override fun strataWorldTime(camera: Camera): WorldFrameTime = WorldFrameTime(camera.partialTickTime, strataRunningTime, strataFrozenTime, camera.isDetached)
}

package dev.s7a.strata.runtime.minecraft.fabric.mixin.camera

import dev.s7a.strata.runtime.minecraft.fabric.WorldCameraClock
import net.minecraft.client.Camera
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.Unique
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

/**
 * A second extraction can reuse the same camera with a different delta tracker.
 * Keep the fraction on the camera that actually interpolated its entity.
 */
@Mixin(Camera::class)
private class WorldCameraMixin : WorldCameraClock {
    @field:Unique
    override var strataWorldPartialTick: Float = 0f
        private set

    @Suppress("UnusedPrivateFunction") // Mixin invokes this when the camera aligns to its entity.
    @Inject(method = ["alignWithEntity(F)V"], at = [At("HEAD")])
    private fun strataCaptureWorldTime(
        partialTick: Float,
        callback: CallbackInfo,
    ) {
        strataWorldPartialTick = partialTick
    }
}

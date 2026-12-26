package dev.s7a.strata.runtime.minecraft.fabric

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext

/**
 * Reads the interpolation fraction from the world pass, including paused frames.
 */
@JvmSynthetic
internal fun WorldRenderContext.worldTime(): WorldFrameTime {
    val running = tickDelta()
    val camera = camera()
    val cameraTime = if (camera.entity?.worldFrozen() == true) 1f else running
    return WorldFrameTime(cameraTime, running, 1f, camera.isDetached)
}

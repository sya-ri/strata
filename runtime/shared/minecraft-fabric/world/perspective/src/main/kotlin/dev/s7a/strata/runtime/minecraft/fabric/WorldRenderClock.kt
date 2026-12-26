package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.Camera

/**
 * Entity timing for the current world pass, owned by the game renderer on the client thread.
 */
internal interface WorldRenderClock {
    /**
     * Combines this pass's entity fractions with the camera that has just been set up.
     */
    fun strataWorldTime(camera: Camera): WorldFrameTime
}

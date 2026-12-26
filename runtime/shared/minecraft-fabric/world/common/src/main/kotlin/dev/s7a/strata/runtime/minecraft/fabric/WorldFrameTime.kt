package dev.s7a.strata.runtime.minecraft.fabric

/**
 * Detached fractions for one world pass. A second pass can reuse the camera while advancing entities.
 * A frozen entity can also use a different fraction from a player in the same pass.
 */
internal class WorldFrameTime(
    val camera: Float,
    private val running: Float = camera,
    private val frozen: Float = running,
    private val detached: Boolean = false,
) {
    /**
     * Uses the camera clock for its first-person attachment. A visible third-person model uses entity time.
     */
    fun attached(cameraEntity: Boolean): Boolean = cameraEntity && detached.not()

    /**
     * Matches the fraction passed to the native renderer for a visible entity.
     */
    fun entityFraction(entityFrozen: Boolean): Float = if (entityFrozen) frozen else running

    /**
     * Shared initial state for panels without a render sample in the current tick.
     */
    companion object {
        /**
         * Start at the previous tick position until a world pass supplies fresh fractions.
         */
        val Start: WorldFrameTime = WorldFrameTime(0f)
    }
}

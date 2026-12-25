package dev.s7a.strata.runtime.minecraft.fabric

/**
 * Places the center of the logical viewport on the anchor.
 *
 * @property blocksPerPixel physical size of one logical pixel in blocks, independent of the GUI scale.
 * @property billboard axes that turn toward the camera.
 * @property yaw fixed Minecraft yaw in degrees, with zero facing south.
 * @property pitch fixed Minecraft pitch in degrees, positive downward.
 * @property seeThrough composite over terrain and clouds while preserving the panel's own alpha.
 * @property affectedByLight sample block and sky light at the final center, or use full brightness when false.
 */
public data class WorldDisplayStyle(
    public val blocksPerPixel: Float = 0.025f,
    public val billboard: Billboard = Billboard.Center,
    public val yaw: Float = 0f,
    public val pitch: Float = 0f,
    public val seeThrough: Boolean = false,
    public val affectedByLight: Boolean = true,
) {
    init {
        require(blocksPerPixel.isFinite() && 0f < blocksPerPixel)
        require(yaw.isFinite() && pitch.isFinite())
    }

    /**
     * Minecraft display billboard constraints. Untracked axes keep their configured angles.
     */
    public enum class Billboard {
        Fixed,

        /**
         * Turn around the vertical axis, keeping pitch fixed.
         */
        Vertical,

        /**
         * Tilt around the horizontal axis, keeping yaw fixed.
         */
        Horizontal,

        /**
         * Follow both camera angles.
         */
        Center,
    }
}

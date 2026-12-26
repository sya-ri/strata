package dev.s7a.strata.runtime.minecraft.fabric

/**
 * Places the center of the logical viewport on the anchor.
 *
 * @property blocksPerPixel physical size of one logical pixel in blocks, independent of the GUI scale.
 * @property yaw horizontal orientation. The default is fixed at zero degrees, facing south.
 * @property pitch vertical tilt. The default is level, with positive angles pointing down.
 * @property seeThrough composite over terrain and clouds while preserving the panel's own alpha.
 * @property affectedByLight sample block and sky light at the final center, or use full brightness when false.
 */
public data class WorldDisplayStyle(
    public val blocksPerPixel: Float = 0.025f,
    public val yaw: Angle = Angle.Fixed(),
    public val pitch: Angle = Angle.Fixed(),
    public val seeThrough: Boolean = false,
    public val affectedByLight: Boolean = true,
) {
    init {
        require(blocksPerPixel.isFinite() && 0f < blocksPerPixel)
    }

    /**
     * Orientation of one axis, independent of how the panel's center moves.
     */
    public sealed interface Angle {
        /**
         * Hold a finite angle in Minecraft degrees relative to the world.
         */
        public data class Fixed(
            public val degrees: Float = 0f,
        ) : Angle {
            init {
                require(degrees.isFinite())
            }
        }

        /**
         * Turn the front of the panel to face the camera on this axis each frame.
         */
        public data object FollowCamera : Angle
    }
}

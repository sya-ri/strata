package dev.s7a.strata.geometry

import dev.s7a.strata.internal.requireUiArgument

/**
 * An immutable non-negative integer extent.
 *
 * @property width the horizontal extent.
 * @property height the vertical extent.
 */
public data class IntSize(
    public val width: Int,
    public val height: Int,
) {
    init {
        requireUiArgument(0 <= width, "Width must be non-negative.")
        requireUiArgument(0 <= height, "Height must be non-negative.")
    }

    /**
     * Common size constants.
     */
    public companion object {
        /**
         * The empty extent.
         */
        public val Zero: IntSize = IntSize(0, 0)
    }
}

package dev.s7a.strata.modifier

import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.internal.requireUiArgument

/**
 * Adds checked distances around the virtual child.
 * The new behavior is appended inside the existing modifier chain.
 * Measurement saturates the child extent plus insets at the largest representable size.
 *
 * @param insets the distances applied to each side.
 * @return this chain with one appended padding modifier.
 */
public fun Modifier.padding(insets: Insets): Modifier = then(PaddingModifier.Element(insets))

/**
 * Adds one distance around every side of the virtual child.
 * The new behavior is appended inside the existing modifier chain.
 *
 * @param all the non-negative distance applied to every side.
 * @return this chain with one appended padding modifier.
 * @throws IllegalArgumentException when [all] is negative.
 */
public fun Modifier.padding(all: Int): Modifier = padding(all, all, all, all)

/**
 * Adds equal horizontal and equal vertical distances around the virtual child.
 * The new behavior is appended inside the existing modifier chain.
 *
 * @param horizontal the non-negative distance applied to the left and right sides.
 * @param vertical the non-negative distance applied to the top and bottom sides.
 * @return this chain with one appended padding modifier.
 * @throws IllegalArgumentException when either distance is negative.
 */
public fun Modifier.padding(
    horizontal: Int,
    vertical: Int,
): Modifier = padding(horizontal, vertical, horizontal, vertical)

/**
 * Adds independently specified distances around the virtual child.
 * Unspecified sides default to zero, and the new behavior is appended inside the existing modifier chain.
 * A trailing inset is limited to the space representable after its leading inset.
 *
 * @param left the non-negative distance applied to the left side.
 * @param top the non-negative distance applied to the top side.
 * @param right the non-negative distance applied to the right side.
 * @param bottom the non-negative distance applied to the bottom side.
 * @return this chain with one appended padding modifier.
 * @throws IllegalArgumentException when any distance is negative.
 */
public fun Modifier.padding(
    left: Int = 0,
    top: Int = 0,
    right: Int = 0,
    bottom: Int = 0,
): Modifier {
    requireUiArgument(0 <= left && 0 <= right, "Horizontal padding must be non-negative.")
    requireUiArgument(0 <= top && 0 <= bottom, "Vertical padding must be non-negative.")
    return padding(
        Insets(
            left = left,
            top = top,
            right = minOf(right, Int.MAX_VALUE - left),
            bottom = minOf(bottom, Int.MAX_VALUE - top),
        ),
    )
}

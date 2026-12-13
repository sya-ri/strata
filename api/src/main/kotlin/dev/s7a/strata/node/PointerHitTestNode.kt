package dev.s7a.strata.node

import dev.s7a.strata.geometry.IntOffset

/**
 * Narrows this node's pointer target inside its measured bounds.
 *
 * Hover, pointer focus, gestures and uncaptured input use the same test.
 * The result never clips children or cancels an existing capture.
 * Nodes without this capability use their full bounds.
 */
public interface PointerHitTestNode {
    /**
     * Returns whether the node accepts a hit at [localPosition] after ancestor clips and its own bounds have passed.
     * [integerTranslation] is true for unscaled placements with integral offsets.
     * The owner can repeat the test during dispatch, so implementations must not mutate state.
     */
    public fun acceptsPointer(
        localPosition: IntOffset,
        integerTranslation: Boolean,
    ): Boolean
}

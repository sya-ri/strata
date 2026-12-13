package dev.s7a.strata.node

import dev.s7a.strata.input.PointerButton

/**
 * Narrows which presses and uncaptured releases a [PointerInputNode] can receive.
 *
 * A scroll viewport uses the first eligible press target to decide whether to defer a tap or hand a drag to a control.
 * A movement-only overlay or a handler for another button can decline the press without blocking that decision.
 * Nodes without this capability remain eligible for every button.
 * The owner may repeat these queries before dispatch, so they must have no side effects.
 * Accepting an event leaves consumption to the ordinary callback.
 */
public interface PointerButtonFilterNode {
    /**
     * Returns whether [button] may reach the node's ordinary press callback.
     */
    public fun acceptsPointerPress(button: PointerButton): Boolean = true

    /**
     * Returns whether [button] may reach the node's ordinary release callback.
     * An existing capture always receives its matching release, even if this filter changes.
     */
    public fun acceptsPointerRelease(button: PointerButton): Boolean = true
}

package dev.s7a.strata.spi

import dev.s7a.strata.node.PointerHoverNode

/**
 * Requests exclusive hover among tooltip anchors in the same input tree.
 *
 * On each move or drag the first hit in pointer order receives true. Every other tooltip receives false,
 * even while the first is waiting for its delay. Ordinary hover observers remain independent.
 */
@InternalStrataRuntimeApi
public interface TooltipHoverNode : PointerHoverNode

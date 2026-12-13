package dev.s7a.strata.internal.platform

import dev.s7a.strata.text.UiText

/**
 * Operation-local table of unresolved text nodes, keyed by reference without calling structural equality or hashing.
 * It never survives a comparison or hash computation.
 */
internal expect class TextTable<V : Any>() {
    /**
     * Returns the previously recorded value for this exact node, if present.
     */
    operator fun get(text: UiText): V?

    /**
     * Records a visit or a completed result for this node.
     */
    operator fun set(
        text: UiText,
        value: V,
    )
}

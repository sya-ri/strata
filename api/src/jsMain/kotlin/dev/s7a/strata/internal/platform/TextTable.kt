package dev.s7a.strata.internal.platform

import dev.s7a.strata.text.UiText

/**
 * Holds only the nodes visited by the active text operation.
 */
internal actual class TextTable<V : Any> actual constructor() {
    private val entries: dynamic = js("new Map()")

    /**
     * Reads a result by object identity.
     */
    actual operator fun get(text: UiText): V? = if (entries.has(text) as Boolean) entries.get(text).unsafeCast<V>() else null

    /**
     * Records the result for this object in the current operation.
     */
    actual operator fun set(
        text: UiText,
        value: V,
    ) {
        entries.set(text, value)
    }
}

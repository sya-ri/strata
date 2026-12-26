package dev.s7a.strata.internal.platform

import dev.s7a.strata.text.UiText
import kotlin.js.JsReference
import kotlin.js.get
import kotlin.js.toJsReference

/**
 * Holds only the nodes visited by the active text operation.
 */
internal actual class TextTable<V : Any> actual constructor() {
    private val entries = TextEntries<JsReference<V>>()

    /**
     * Reads a result by object identity.
     */
    actual operator fun get(text: UiText): V? = entries.get(text.toJsReference())?.get()

    /**
     * Records the result for this object in the current operation.
     */
    actual operator fun set(
        text: UiText,
        value: V,
    ) {
        entries.set(text.toJsReference(), value.toJsReference())
    }
}

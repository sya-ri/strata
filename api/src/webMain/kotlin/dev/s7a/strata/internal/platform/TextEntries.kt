package dev.s7a.strata.internal.platform

import dev.s7a.strata.text.UiText
import kotlin.js.JsAny
import kotlin.js.JsName
import kotlin.js.JsReference

/**
 * Native storage keyed by object identity without Kotlin hashing or equality.
 */
@JsName("Map")
internal external class TextEntries<V : JsAny> {
    /**
     * Looks up the exact key reference.
     */
    fun get(key: JsReference<UiText>): V?

    /**
     * Replaces the value attached to the key.
     */
    fun set(
        key: JsReference<UiText>,
        value: V,
    )
}

package dev.s7a.strata.runtime.web

import kotlin.js.JsAny
import kotlin.js.JsName

/**
 * Native storage keyed by object identity without Kotlin hashing or equality.
 */
@JsName("Map")
internal external class NativeMap<K : JsAny, V : JsAny> {
    /**
     * Looks up the exact key reference.
     */
    fun get(key: K): V?

    /**
     * Replaces the value attached to the key.
     */
    fun set(
        key: K,
        value: V,
    )

    /**
     * Releases the entry and reports whether the key was present.
     */
    fun delete(key: K): Boolean

    /**
     * Visits current entries synchronously.
     */
    fun forEach(action: (V, K) -> Unit)

    /**
     * Releases all entries.
     */
    fun clear()
}

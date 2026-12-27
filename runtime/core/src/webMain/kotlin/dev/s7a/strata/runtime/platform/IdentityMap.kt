package dev.s7a.strata.runtime.platform

import kotlin.js.JsReference
import kotlin.js.get
import kotlin.js.toJsReference

/**
 * Owner-agent native JavaScript registry comparing object keys by identity.
 * Clearing releases all current keys and values; no historical references are retained.
 */
internal actual class IdentityMap<K : Any, V> actual constructor() {
    private val entries = NativeMap<JsReference<K>, JsReference<Value<V>>>()

    private class Value<V>(
        val item: V,
    )

    /**
     * Detached snapshot of current values, with no ordering guarantee.
     */
    actual val values: List<V> get() =
        buildList {
            entries.forEach { value, _ -> add(value.get().item) }
        }

    /**
     * Reads a value without invoking caller equality or hashing.
     */
    actual operator fun get(key: K): V? = entries.get(key.toJsReference())?.get()?.item

    /**
     * Replaces the value associated with the exact key identity.
     */
    actual operator fun set(
        key: K,
        value: V,
    ) {
        entries.set(key.toJsReference(), Value(value).toJsReference())
    }

    /**
     * Releases the exact key and returns its former value, or null.
     */
    actual fun remove(key: K): V? {
        val previous = get(key)
        entries.delete(key.toJsReference())
        return previous
    }

    /**
     * Releases all currently registered keys and values.
     */
    actual fun clear() {
        entries.clear()
    }
}

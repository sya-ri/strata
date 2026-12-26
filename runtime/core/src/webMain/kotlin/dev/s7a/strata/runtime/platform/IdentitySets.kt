package dev.s7a.strata.runtime.platform

import kotlin.js.JsReference
import kotlin.js.get
import kotlin.js.toJsReference

/**
 * Creates a set backed by JavaScript object identity.
 */
internal actual fun <T : Any> identitySet(): MutableSet<T> = JsIdentitySet()

private class JsIdentitySet<T : Any> : AbstractMutableSet<T>() {
    private val values = NativeMap<JsReference<T>, JsReference<T>>()
    override val size: Int get() = values.size

    override fun contains(element: T): Boolean = values.get(element.toJsReference()) != null

    override fun add(element: T): Boolean {
        if (contains(element)) return false
        val key = element.toJsReference()
        values.set(key, key)
        return true
    }

    override fun remove(element: T): Boolean = values.delete(element.toJsReference())

    override fun clear() {
        values.clear()
    }

    override fun iterator(): MutableIterator<T> {
        val snapshot =
            buildList {
                values.forEach { value, _ -> add(value.get()) }
            }.iterator()
        return object : MutableIterator<T> {
            private var current: T? = null

            override fun hasNext(): Boolean = snapshot.hasNext()

            override fun next(): T = snapshot.next().also { current = it }

            override fun remove() {
                this@JsIdentitySet.remove(checkNotNull(current) { "Iterator removal requires a preceding next." })
                current = null
            }
        }
    }
}

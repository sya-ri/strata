package dev.s7a.strata.component

/**
 * Ordered, owner-confined subscriptions for synchronous component invalidation.
 *
 * Membership is sampled once per outer write, with a live token lookup immediately before delivery.
 * A callback that writes back is excluded for the rest of this publication, so each restart
 * consumes a different writer and even a cycle of feedback writes has a finite bound.
 * Readers receive the latest value again if an earlier delivery became stale.
 */
internal class ComponentObservers<T : Any> {
    private val callbacks = linkedMapOf<Any, (T) -> Unit>()
    private var snapshot: List<Any>? = null
    private var notifying = false
    private var pending: T? = null
    private var pendingOrigin: Any? = null

    /**
     * Registers an independent subscription even when the same function is already present.
     */
    fun add(callback: (T) -> Unit): Any {
        val token = Any()
        callbacks[token] = callback
        snapshot = null
        return token
    }

    /**
     * Releases the callback immediately, including during an active notification.
     */
    fun remove(token: Any) {
        if (callbacks.remove(token) != null) snapshot = null
    }

    /**
     * Checks that a geometry publisher still belongs to this state.
     */
    operator fun contains(token: Any): Boolean = token in callbacks

    /**
     * Delivers committed values to live readers, rethrowing the first failure after independent deliveries.
     */
    fun publish(
        value: T,
        origin: Any? = null,
    ) {
        if (notifying) {
            pending = value
            pendingOrigin = origin
            return
        }
        if (callbacks.isEmpty()) return
        val active = snapshot ?: callbacks.keys.toList().also { snapshot = it }
        notifying = true
        try {
            deliver(active, value, origin)
        } finally {
            notifying = false
            pending = null
            pendingOrigin = null
        }
    }

    private fun deliver(
        active: List<Any>,
        value: T,
        origin: Any?,
    ) {
        var current = value
        var skip = origin
        var writers: MutableSet<Any>? = null
        var failure: Throwable? = null
        var index = 0
        while (index < active.size) {
            val token = active[index++]
            val callback = callbacks[token]
            if (callback == null || token === skip || writers?.contains(token) == true) continue
            val error = runCatching { callback(current) }.exceptionOrNull()
            if (error != null) {
                if (failure == null) {
                    failure = error
                } else if (failure !== error) {
                    failure.addSuppressed(error)
                }
            }
            val next = pending
            if (next != null) {
                current = next
                skip = pendingOrigin
                pending = null
                if (writers == null) writers = mutableSetOf()
                writers.add(token)
                index = 0
            }
        }
        failure?.let { throw it }
    }
}

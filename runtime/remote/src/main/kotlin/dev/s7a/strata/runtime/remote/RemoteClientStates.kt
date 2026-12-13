@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.remote

import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.RuntimeExecutionOwner

/**
 * Execution-owner-confined presentation-state store bounded by the current decoded screen and its negotiated entry limit.
 * Keys combine a remote identity and a trusted type token; removed identities and terminal screens release their entries.
 * Preparation runs before declaration evaluation, so incoming values never mutate state from a render callback.
 * The admitted and incoming sets each fit one negotiated limit. Fresh entries are staged until retirement succeeds.
 * Failed preparation discards staged ownership. A session failure still closes the store because a reused value may have changed.
 * Editable membership uses the same keys and admission order, contains only current entries, and is cleared before release callbacks.
 * Every current editable entry is polled, including distinct keys sharing a value; membership never caches authoritative values.
 */
public class RemoteClientStates internal constructor(
    private val limits: RemoteLimits,
) : AutoCloseable {
    private val owner = RuntimeExecutionOwner.current()
    private val values = mutableMapOf<Key, Entry>()
    private val retained = mutableSetOf<Key>()
    private val staged = mutableMapOf<Key, Entry>()
    private val editable: MutableList<EditableEntry> = ArrayList()
    private var phase = Phase.Idle
    private var flushing = false
    private var preparingEntry = false

    /**
     * Creates or updates a typed presentation value from a registered preparation callback.
     * [release] runs exactly once when the value is retired, including terminal failure cleanup.
     * Creation and update callbacks cannot reenter preparation; closing from either callback invalidates this operation.
     * A fresh factory result returned after close is released instead of admitted; callback failures remain primary.
     */
    public fun <T : Any> prepare(
        identity: Long,
        key: RemoteStateKey<T>,
        create: () -> T,
        update: (T) -> Unit,
        release: (T) -> Unit = {},
    ) {
        checkOwner()
        check(phase == Phase.Preparing) { "Remote state can only be prepared before declaration evaluation." }
        require(0 < identity) { "Remote state identities must be positive." }
        check(preparingEntry.not()) { "Remote state preparation cannot reenter an entry callback." }
        preparingEntry = true
        try {
            val address = Key(identity, key)
            if (retained.size == limits.collectionEntries && (address in retained).not()) {
                throw RemoteProtocolException(RemoteFailure.ResourceLimit, "Too many retained remote values.")
            }
            val entry =
                values[address] ?: staged[address] ?: run {
                    val value = create()
                    if (phase != Phase.Preparing) {
                        release(value)
                        error("Remote state closed before a factory result could be admitted.")
                    }
                    val onRelease = { release(value) }
                    val admitted =
                        if (value is RemoteEditableValue) {
                            EditableEntry(address, value, onRelease)
                        } else {
                            Entry(value, onRelease)
                        }
                    staged[address] = admitted
                    admitted
                }
            retained.add(address)
            update(key.type.javaObjectType.cast(entry.value))
            check(phase == Phase.Preparing) { "Remote state closed during its update callback." }
        } finally {
            preparingEntry = false
        }
    }

    /**
     * Reads a value previously prepared for the same typed identity without creating or mutating it.
     */
    public fun <T : Any> get(
        identity: Long,
        key: RemoteStateKey<T>,
    ): T {
        checkOwner()
        check(phase == Phase.Idle) { "Remote state is not available for declaration evaluation." }
        return key.type.javaObjectType.cast(values.getValue(Key(identity, key)).value)
    }

    /**
     * Flushes current editable values once; nested action allocation never recursively flushes the store.
     */
    public fun flushEdits(actions: RemoteClientActions) {
        checkOwner()
        check(phase == Phase.Idle) { "Remote edits require an active idle state store." }
        if (flushing) return
        flushing = true
        try {
            val iterator = editable.iterator()
            while (iterator.hasNext()) {
                iterator.next().flushEdits(actions)
                check(phase == Phase.Idle) { "Remote state closed during edit polling." }
            }
        } finally {
            flushing = false
        }
    }

    /**
     * Runs one complete preparation phase and retires presentation entries omitted by the next declaration.
     */
    @Suppress("TooGenericExceptionCaught") // Every factory, update or release failure must discard unpublished entries before propagation.
    internal fun update(prepare: () -> Unit) {
        checkOwner()
        check(phase == Phase.Idle && flushing.not()) { "Remote state preparation cannot reenter another store operation." }
        phase = Phase.Preparing
        retained.clear()
        try {
            prepare()
            check(phase == Phase.Preparing) { "Remote state closed during preparation." }
            phase = Phase.Retiring
            retireEntries()
            staged.forEach { (address, entry) ->
                values[address] = entry
                if (entry is EditableEntry) editable.add(entry)
            }
            staged.clear()
        } catch (failure: Throwable) {
            if (staged.isNotEmpty()) {
                phase = Phase.Retiring
                val discarded = staged.values.toList()
                staged.clear()
                releaseEntries(discarded, failure)
            }
            throw failure
        } finally {
            retained.clear()
            if (phase != Phase.Closed) phase = Phase.Idle
        }
    }

    override fun close() {
        checkOwner()
        if (phase == Phase.Closed) return
        phase = Phase.Closed
        val retiring = values.values + staged.values
        values.clear()
        staged.clear()
        editable.clear()
        retained.clear()
        releaseEntries(retiring, null)?.let { throw it }
    }

    private fun releaseEntries(
        retiring: List<Entry>,
        initialFailure: Throwable?,
    ): Throwable? {
        var failure = initialFailure
        retiring.forEach { entry ->
            runCatching(entry.release).exceptionOrNull()?.let { caught ->
                val primary = failure
                if (primary == null) {
                    failure = caught
                } else if (primary !== caught) {
                    primary.addSuppressed(caught)
                }
            }
        }
        return failure
    }

    /**
     * Returns whether a previous view has already prepared this source in the current declaration.
     */
    internal fun prepared(
        identity: Long,
        key: RemoteStateKey<*>,
    ): Boolean {
        checkOwner()
        check(phase == Phase.Preparing) { "Remote bindings can only be selected during preparation." }
        return Key(identity, key) in retained
    }

    private fun checkOwner() {
        check(RuntimeExecutionOwner.current() == owner) { "Remote presentation state belongs to another execution owner." }
    }

    private fun retireEntries() {
        val obsolete = values.keys.filter { (it in retained).not() }
        editable.removeAll { (it.key in retained).not() }
        runCatching {
            obsolete.forEach { address ->
                val entry = values.remove(address)
                entry?.release?.invoke()
                check(phase == Phase.Retiring) { "Remote state closed during retirement." }
            }
        }.exceptionOrNull()?.let { failure ->
            // Unretired entries still belong to values after a failed callback; preserve their original polling order.
            editable.clear()
            values.values.forEach { entry ->
                if (entry is EditableEntry) editable.add(entry)
            }
            throw failure
        }
    }

    private data class Key(
        val identity: Long,
        val type: RemoteStateKey<*>,
    )

    private open class Entry(
        val value: Any,
        val release: () -> Unit,
    )

    private class EditableEntry(
        val key: Key,
        value: RemoteEditableValue,
        release: () -> Unit,
    ) : Entry(value, release) {
        fun flushEdits(actions: RemoteClientActions) {
            (value as RemoteEditableValue).flushEdits(actions)
        }
    }

    private enum class Phase { Idle, Preparing, Retiring, Closed }
}

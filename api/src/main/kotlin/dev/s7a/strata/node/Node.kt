package dev.s7a.strata.node

import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiSession
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Base retained node with phase invalidation only.
 *
 * A newly constructed node is detached and unowned.
 * The runtime may claim it once, keeps that claim through detachment and disposal, and retires it permanently after cleanup.
 * Concrete behavior is expressed by capability interfaces.
 * Nodes acquire external resources from lifecycle attachment, never from their constructors.
 */
@OptIn(ExperimentalAtomicApi::class)
public abstract class Node {
    private val binding = AtomicReference<BindingState>(BindingState.Unclaimed)

    /**
     * Session owning this node; resolved at event delivery, independently of declaration scopes.
     */
    protected val uiSession: UiSession
        get() = checkNotNull((binding.load() as? ActiveBinding)?.session) { "Event delivery requires a session-bound node." }

    /**
     * Whether an owner-thread subscription may still deliver changes to this node.
     * Cleanup retires all affected observers before any cancellation, detach or dispose callback can publish to a sibling.
     * Subscriptions still need to be released by their owner.
     */
    protected val acceptsObservedChanges: Boolean
        get() = (binding.load() as? ActiveBinding)?.acceptingChanges == true

    /**
     * Stops observer delivery to a departing node while preserving its session for final input callbacks.
     * Called by the owning runtime before subtree cleanup. Direct invalidation remains subject to the runtime's lifecycle checks.
     */
    @InternalStrataRuntimeApi
    public fun beginCleanup() {
        (binding.load() as? ActiveBinding)?.acceptingChanges = false
    }

    /**
     * Marks affected phases dirty for a node-local state change.
     *
     * The runtime callback enforces owner-thread validation before recording the mask.
     * That callback also rejects invalidation after cleanup has started.
     * This includes the interval while [LifecycleNode.detach] or [LifecycleNode.dispose] is running.
     *
     * Invalidation is legal only while this node is runtime-bound and cleanup has not started.
     * It throws before binding, during cleanup, and after disposal.
     *
     * @param mask phases affected by the state change.
     * @throws IllegalStateException when this node is not runtime-bound or cleanup has started.
     * It is also thrown when the runtime callback rejects the calling thread.
     */
    protected fun invalidate(mask: DirtyMask) {
        val active = binding.load() as? ActiveBinding
        checkNotNull(active) { "Node invalidation requires a runtime-bound node." }.callback.invoke(mask)
    }

    /**
     * Binds this never-owned node to a runtime invalidation callback.
     *
     * The privileged runtime invokes the returned idempotent release only after disposal has been attempted.
     * Release retires this node permanently, and another runtime claim is impossible after retirement.
     *
     * @param callback the runtime callback that records invalidation and validates its thread.
     * @return an idempotent release function that retires this node after disposal is attempted.
     * @throws IllegalStateException when this node is already bound or retired.
     */
    @InternalStrataRuntimeApi
    public fun bindRuntime(
        session: UiSession? = null,
        callback: (DirtyMask) -> Unit,
    ): () -> Unit {
        val active = ActiveBinding(session, callback)
        check(binding.compareAndSet(BindingState.Unclaimed, active)) {
            "Node is already bound or retired."
        }
        return {
            val _ = binding.compareAndSet(active, BindingState.Retired)
        }
    }

    private sealed interface BindingState {
        /**
         * A node that has never been bound.
         */
        data object Unclaimed : BindingState

        /**
         * A node whose lifecycle and invalidation binding has permanently ended.
         */
        data object Retired : BindingState
    }

    /**
     * The one active callback claim for a node.
     *
     * @property callback runtime invalidation callback.
     */
    private class ActiveBinding(
        val session: UiSession?,
        val callback: (DirtyMask) -> Unit,
    ) : BindingState {
        var acceptingChanges = true
    }
}

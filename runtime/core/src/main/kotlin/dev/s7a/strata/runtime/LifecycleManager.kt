package dev.s7a.strata.runtime

import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiSession

/**
 * Owns node binding, parent-first attachment, and descendant-first cleanup.
 *
 * The owning tree invokes this manager only under its construction execution owner.
 * Cleanup runs the input-release hook before each entry's detach and dispose, and aggregates failures while attempting every resource.
 *
 * @param beforeEntryCleanup callback that clears entry-owned input before lifecycle resources are released.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class LifecycleManager(
    private val registry: NodeOwnershipRegistry,
    private val ownerGuard: OwnerGuard,
    private val dirtyTracker: DirtyTracker,
    private val eventSession: UiSession? = null,
    private val beforeEntryCleanup: (RetainedEntry) -> Unit,
) {
    /**
     * Binds [retained] immediately after its creation and claims its node identity.
     *
     * @param retained the detached retained node to bind.
     * @throws IllegalStateException when the node is already owned or retired.
     */
    fun bind(retained: RetainedEntry) {
        registry.claim(retained.node)
        val binding =
            runCatching {
                retained.node.bindRuntime(eventSession) { mask ->
                    ownerGuard.check()
                    check(retained.cleanupStarted.not()) { "Node invalidation is unavailable during cleanup." }
                    dirtyTracker.record(retained, mask)
                }
            }.onFailure { registry.release(retained.node) }.getOrThrow()
        retained.bindingRelease = binding
    }

    /**
     * Attaches only this component and its modifiers before a caller-owned parent-first traversal.
     * Descendants remain untouched so deferred reconciliation can replace them before their own visit.
     *
     * @param retained the installed node whose local attachment is required.
     */
    fun attachCurrent(retained: RetainedNode) {
        if (retained.hasPendingAttachments.not()) return
        retained.modifiers.forEach { modifier -> attachModifier(modifier) }
        if (retained.attachAttempted) {
            return
        }
        retained.attachAttempted = true
        val lifecycle = retained.node as? LifecycleNode
        lifecycle?.attach()
    }

    /**
     * Attaches one newly installed modifier without revisiting its component owner.
     *
     * @param retained the modifier to attach.
     */
    fun attachModifier(retained: RetainedModifier) {
        if (retained.attachAttempted.not()) {
            retained.attachAttempted = true
            (retained.node as? LifecycleNode)?.attach()
        }
        retained.overlay?.let(::attachPending)
    }

    /**
     * Attaches newly installed nodes while preserving existing lifecycle state.
     *
     * @param retained the installed root to scan.
     */
    fun attachPending(retained: RetainedNode) {
        if (retained.hasPendingAttachments.not()) return
        attachCurrent(retained)
        val children = retained.attachmentChildren
        for (index in children.indices) attachPending(children[index])
        retained.refreshTraversalSummary(propagate = false)
    }

    /**
     * Cleans [retained] in reverse declaration order, returning the first failure.
     *
     * Every node is pre-marked before the first callback so invalidation from any cleanup callback is rejected.
     * Binding and identity ownership remain held through detach and dispose, then become permanently retired.
     *
     * @param retained the subtree to clean.
     * @return the first cleanup failure, with later distinct failures suppressed on it.
     */
    fun cleanup(retained: RetainedNode): Throwable? {
        prepareCleanup(retained)
        val failures = FailureAccumulator()
        cleanupNode(retained, failures)
        return failures.first
    }

    /**
     * Cleans one removed modifier and leaves its component owner untouched.
     *
     * @param retained the removed modifier entry.
     * @return the first cleanup failure, if any.
     */
    fun cleanupModifier(retained: RetainedModifier): Throwable? {
        markCleanupStarted(retained)
        retained.overlay?.let(::prepareCleanup)
        val failures = FailureAccumulator()
        cleanupNode(retained, failures)
        return failures.first
    }

    /**
     * Rejects invalidation from every subtree entry before terminal input cancellation or lifecycle cleanup begins.
     *
     * This owner-confined operation clears shared paint snapshots without invoking callbacks and is safe to repeat before [cleanup].
     *
     * @param retained subtree whose node ownership is entering cleanup.
     */
    fun prepareCleanup(retained: RetainedNode) {
        markCleanupStarted(retained)
        retained.clearTraversalSummary()
        val parent = retained.logicalParent
        if (parent != null && parent.cleanupStarted.not()) parent.refreshTraversalSummary()
        retained.modifiers.forEach { modifier ->
            markCleanupStarted(modifier)
            modifier.overlay?.let(::prepareCleanup)
        }
        retained.children.forEach(::prepareCleanup)
    }

    private fun markCleanupStarted(retained: RetainedEntry) {
        retained.cleanupStarted = true
        retained.node.beginCleanup()
        retained.childMeasurePass = null
        retained.childLayoutPass = null
        retained.parentMeasurePass = null
        retained.parentLayoutPass = null
        retained.parentOffset = null
        retained.paintSnapshot = null
        retained.paintSubtreeDirty = true
        var ancestor = retained.parent
        while (ancestor != null) {
            if (ancestor.paintSnapshot == null && ancestor.paintSubtreeDirty) break
            ancestor.paintSnapshot = null
            ancestor.paintSubtreeDirty = true
            ancestor = ancestor.parent
        }
    }

    private fun cleanupNode(
        retained: RetainedNode,
        failures: FailureAccumulator,
    ) {
        retained.children.asReversed().forEach { child -> cleanupNode(child, failures) }
        cleanupNodeEntry(retained, failures)
        retained.modifiers.asReversed().forEach { modifier -> cleanupNode(modifier, failures) }
    }

    private fun cleanupNode(
        retained: RetainedModifier,
        failures: FailureAccumulator,
    ) {
        retained.overlay?.let { cleanupNode(it, failures) }
        retained.overlay = null
        cleanupNodeEntry(retained, failures)
    }

    private fun cleanupNodeEntry(
        retained: RetainedEntry,
        failures: FailureAccumulator,
    ) {
        retained.transformedPaint = null
        retained.paintSnapshot = null
        failures.capture { beforeEntryCleanup(retained) }
        val lifecycle = retained.node as? LifecycleNode
        if (lifecycle != null && retained.attachAttempted && retained.detachAttempted.not()) {
            retained.detachAttempted = true
            failures.capture { lifecycle.detach() }
        }
        if (retained.disposeAttempted.not()) {
            retained.disposeAttempted = true
            if (lifecycle != null) {
                failures.capture { lifecycle.dispose() }
            }
        }
        val release = retained.bindingRelease
        retained.bindingRelease = null
        if (release != null) {
            failures.capture { release() }
        }
        registry.release(retained.node)
    }
}

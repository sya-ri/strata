package dev.s7a.strata.runtime

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.modifier.ModifierElement
import dev.s7a.strata.modifier.RootOverlayModifierElement
import dev.s7a.strata.node.ConstrainedChildrenNode
import dev.s7a.strata.node.DeclarationProjectionNode
import dev.s7a.strata.node.DeferredContentNode
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.DynamicChildrenNode
import dev.s7a.strata.node.ReactiveContentNode
import dev.s7a.strata.node.StateObserverNode
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.StateObservation

/**
 * Reconciles immutable descriptions into retained nodes with linear direct-sibling matching.
 */
@OptIn(InternalStrataRuntimeApi::class)
@Suppress("TooManyFunctions", "TooGenericExceptionCaught")
internal class Reconciler(
    private val lifecycle: LifecycleManager,
    private val dirtyTracker: DirtyTracker,
    private val observedSources: ObservedSourceRegistry = ObservedSourceRegistry(),
    private val observationOwner: () -> StateObservation? = { null },
) {
    private val provisionalRoots: MutableSet<RetainedNode> = LinkedHashSet()
    private var pendingContent = false

    /**
     * Reconciles pending declarations before cache selection, leaving phase invalidation to actual child changes.
     */
    fun refreshObservedContent(
        root: RetainedNode,
        validator: DescriptionValidator,
    ): Boolean {
        val sourceUpdates = observedSources.takeContentUpdates()
        if (pendingContent.not() && sourceUpdates.not()) return false
        pendingContent = false
        refreshDeferred(root, validator)
        observedSources.takeContentUpdates()
        return true
    }

    private fun refreshDeferred(
        root: RetainedNode,
        validator: DescriptionValidator,
    ) {
        if (root.traversalSummaryDirty) root.refreshTraversalSummary(propagate = false)
        if (root.hasContentParticipants.not() && root.hasPendingAttachments.not()) return
        lifecycle.attachCurrent(root)
        synchronizeObservers(root)
        val deferred = root.node as? DeferredContentNode
        if (deferred != null && deferred.pendingContentReasons.isNotEmpty()) {
            val descriptions = evaluateChildren(root, deferred)
            reconcileDynamicChildren(root, descriptions, validator)
        }
        val children = root.refreshChildren
        for (index in children.indices) refreshDeferred(children[index], validator)
        root.modifiers.forEach { modifier -> modifier.overlay?.let { refreshDeferred(it, validator) } }
        if (root.hasPendingAttachments || root.traversalSummaryDirty) root.refreshTraversalSummary(propagate = false)
    }

    private fun synchronizeObservers(root: RetainedNode) {
        for (index in root.modifiers.indices) {
            (root.modifiers[index].node as? StateObserverNode)?.let(observedSources::synchronize)
        }
        (root.node as? StateObserverNode)?.let(observedSources::synchronize)
    }

    /**
     * Reconciles [description] against [previous] without attaching new nodes.
     *
     * @param previous the currently installed root, if any.
     * @param description the validated incoming root description.
     * @return the root that should become installed before attachment.
     */
    fun reconcileRoot(
        previous: RetainedNode?,
        description: Element,
    ): RetainedNode {
        if (previous == null) {
            return createDetached(description)
        }
        if (isCompatible(previous, description)) {
            updateInPlace(previous, description)
            return previous
        }
        val replacement = createDetached(description)
        val oldFailure = lifecycle.cleanup(previous)
        if (oldFailure != null) {
            val failures = FailureAccumulator(oldFailure)
            failures.addOptional(lifecycle.cleanup(replacement))
            provisionalRoots.remove(replacement)
            failures.throwFirst()
        }
        return replacement
    }

    /**
     * Marks an installed root as no longer provisional.
     *
     * @param root the root now reachable from the tree.
     */
    fun markInstalled(root: RetainedNode) {
        provisionalRoots.remove(root)
    }

    /**
     * Cleans every detached provisional subtree left by a failed reconciliation.
     *
     * @return the first cleanup failure, with later failures suppressed.
     */
    fun cleanupProvisionals(): Throwable? {
        val failures = FailureAccumulator()
        provisionalRoots.toList().asReversed().forEach { provisional ->
            failures.addOptional(lifecycle.cleanup(provisional))
        }
        provisionalRoots.clear()
        return failures.first
    }

    /**
     * Reconciles every dynamic-child capability before the next measure pass.
     *
     * @param root installed retained root to refresh parent-first.
     * @param validator validator applied before each dynamic sibling mutation.
     */
    fun refreshDynamicChildren(
        root: RetainedNode,
        validator: DescriptionValidator,
    ) {
        if (root.traversalSummaryDirty) root.refreshTraversalSummary(propagate = false)
        if (root.hasContentParticipants.not() && root.hasPendingAttachments.not()) return
        lifecycle.attachCurrent(root)
        synchronizeObservers(root)
        val dynamic = root.node as? DynamicChildrenNode
        if (dynamic != null && dynamic !is ConstrainedChildrenNode) {
            val descriptions = evaluateChildren(root, dynamic)
            reconcileDynamicChildren(root, descriptions, validator)
        }
        val children = root.refreshChildren
        for (index in children.indices) refreshDynamicChildren(children[index], validator)
        root.modifiers.forEach { modifier -> modifier.overlay?.let { refreshDynamicChildren(it, validator) } }
        if (root.hasPendingAttachments || root.traversalSummaryDirty) root.refreshTraversalSummary(propagate = false)
    }

    /**
     * Reconciles bounded dynamic declarations after projection-only metadata preparation, without presentation phases.
     */
    fun refreshProjectedChildren(
        root: RetainedNode,
        validator: DescriptionValidator,
    ) {
        if (root.traversalSummaryDirty) root.refreshTraversalSummary(propagate = false)
        if (root.hasContentParticipants.not() && root.hasPendingAttachments.not()) return
        lifecycle.attachCurrent(root)
        synchronizeObservers(root)
        (root.node as? DeclarationProjectionNode)?.prepareDeclaration()
        (root.node as? DynamicChildrenNode)?.let { dynamic ->
            reconcileDynamicChildren(root, evaluateChildren(root, dynamic), validator)
        }
        val children = root.refreshChildren
        for (index in children.indices) refreshProjectedChildren(children[index], validator)
        root.modifiers.forEach { modifier -> modifier.overlay?.let { refreshProjectedChildren(it, validator) } }
        if (root.hasPendingAttachments || root.traversalSummaryDirty) root.refreshTraversalSummary(propagate = false)
    }

    /**
     * Reconciles constraint-dependent children inside the active ancestor measurement pass.
     * Structural invalidation still updates layout, paint and semantics; ancestor measurement already in progress consumes this work.
     */
    fun refreshConstrainedChildren(
        root: RetainedNode,
        constraints: Constraints,
        validator: DescriptionValidator,
    ) {
        val constrained = root.node as? ConstrainedChildrenNode ?: return
        val measuringAncestors =
            generateSequence<RetainedEntry>(root) { it.parent }
                .filter { DirtyPhase.Measure !in it.dirty }
                .toList()
        val descriptions = constrained.dynamicChildren(constraints)
        // Ancestor summaries were already visited before constraint-dependent measurement began.
        reconcileDynamicChildren(root, descriptions, validator, propagateSummary = true)
        val children = root.refreshChildren
        for (index in children.indices) refreshDynamicChildren(children[index], validator)
        root.modifiers.forEach { modifier -> modifier.overlay?.let { refreshDynamicChildren(it, validator) } }
        lifecycle.attachPending(root)
        measuringAncestors.forEach { it.dirty -= DirtyMask.of(DirtyPhase.Measure) }
    }

    private fun reconcileDynamicChildren(
        root: RetainedNode,
        descriptions: List<Element>,
        validator: DescriptionValidator,
        propagateSummary: Boolean = false,
    ) {
        var depth = 1
        var ancestor = root.parent
        while (ancestor != null) {
            depth++
            ancestor = ancestor.parent
        }
        if (root.dynamicDescriptions === descriptions && root.dynamicDepth == depth) return
        val admitted = if (validator.acceptsChildren(descriptions, depth)) descriptions else emptyList()
        if (root.children.isNotEmpty() || admitted.isNotEmpty()) {
            reconcileChildren(root, admitted, propagateSummary = propagateSummary)
        }
        root.dynamicDescriptions = admitted
        root.dynamicDepth = depth
    }

    private fun createDetached(description: Element): RetainedNode {
        val retained = createSubtree(description)
        provisionalRoots.add(retained)
        return retained
    }

    private fun evaluateChildren(
        retained: RetainedNode,
        dynamic: DynamicChildrenNode,
    ): List<Element> {
        val deferred = dynamic as? DeferredContentNode
        return if (deferred == null || deferred.pendingContentReasons.isEmpty()) {
            dynamic.dynamicChildren()
        } else {
            evaluateObservedChildren(retained, deferred)
        }
    }

    private fun evaluateObservedChildren(
        retained: RetainedNode,
        deferred: DeferredContentNode,
    ): List<Element> {
        if (deferred !is ReactiveContentNode) return deferred.dynamicChildren()
        val observation =
            retained.contentObservation ?: observationOwner()
                ?.fork {
                    if (retained.cleanupStarted.not()) {
                        deferred.invalidateObservedContent()
                        pendingContent = true
                    }
                }?.also { retained.contentObservation = it }
        return observation?.evaluate(deferred::dynamicChildren) ?: deferred.dynamicChildren()
    }

    private fun createSubtree(description: Element): RetainedNode {
        val node = description.type.createErased(description)
        val retained = RetainedNode(description, node, null)
        if (node is DeferredContentNode) pendingContent = true
        lifecycle.bind(retained)
        val result =
            runCatching {
                createModifiers(retained, description.modifier.elements())
                description.children.forEach { childDescription ->
                    val child = createSubtree(childDescription)
                    child.logicalParent = retained
                    linkEntries(child)
                    retained.children.add(child)
                }
                linkEntries(retained)
            }
        return result
            .getOrElse { failure ->
                val failures = FailureAccumulator(failure)
                failures.addOptional(lifecycle.cleanup(retained))
                failures.throwFirst()
            }.let { retained }
    }

    private fun updateInPlace(
        retained: RetainedNode,
        description: Element,
    ) {
        val previous = retained.element
        if (previous === description) return
        val mask = description.type.updateErased(previous, description, retained.node)
        if (retained.node is DeferredContentNode) pendingContent = true
        // Exact immutable chain identity preserves membership; structural child reconciliation still refreshes ancestry.
        val modifierUpdate =
            if (previous.modifier === description.modifier) {
                null
            } else {
                reconcileModifiers(retained, description.modifier.elements())
            }
        retained.element = description
        dirtyTracker.record(retained, mask)
        if (modifierUpdate != null) {
            modifierUpdate.masks.forEach { update -> dirtyTracker.record(update.entry, update.mask) }
            if (modifierUpdate.structural) {
                dirtyTracker.structural(retained)
            }
        }
        if (retained.node is DynamicChildrenNode) return
        if (retained.children.isEmpty() && description.children.isEmpty()) return
        reconcileChildren(retained, description.children)
    }

    private fun createModifiers(
        retained: RetainedNode,
        descriptions: List<ModifierElement>,
    ) {
        descriptions.forEach { description ->
            val node = description.type.createErased(description)
            val modifier = RetainedModifier(description, node)
            lifecycle.bind(modifier)
            retained.modifiers.add(modifier)
            reconcileOverlay(retained, modifier, description)
        }
    }

    private fun reconcileModifiers(
        retained: RetainedNode,
        descriptions: List<ModifierElement>,
    ): ModifierUpdate {
        val oldModifiers = retained.modifiers.toList()
        val nextModifiers = ArrayList<RetainedModifier>(descriptions.size)
        val reused = mutableSetOf<RetainedModifier>()
        val created = ArrayList<RetainedModifier>()
        val updates = ArrayList<ModifierMask>()
        var removed = emptyList<RetainedModifier>()
        try {
            descriptions.forEachIndexed { index, description ->
                val previous = oldModifiers.getOrNull(index)
                if (previous != null && previous.element.type === description.type) {
                    val mask =
                        if (previous.element === description) {
                            DirtyMask.None
                        } else {
                            description.type.updateErased(previous.element, description, previous.modifierNode)
                        }
                    previous.element = description
                    reconcileOverlay(retained, previous, description)
                    reused.add(previous)
                    nextModifiers.add(previous)
                    updates.add(ModifierMask(previous, mask))
                } else {
                    val node = description.type.createErased(description)
                    val modifier = RetainedModifier(description, node)
                    lifecycle.bind(modifier)
                    created.add(modifier)
                    nextModifiers.add(modifier)
                    reconcileOverlay(retained, modifier, description)
                }
            }
            removed = oldModifiers.filter { modifier -> reused.contains(modifier).not() }
            retained.modifiers.clear()
            retained.modifiers.addAll(nextModifiers)
            linkEntries(retained)
            val removedFailures = FailureAccumulator()
            removed.asReversed().forEach { modifier ->
                removedFailures.addOptional(lifecycle.cleanupModifier(modifier))
            }
            removedFailures.first?.let { removedFailures.throwFirst() }
            return ModifierUpdate(
                updates,
                oldModifiers.size != nextModifiers.size ||
                    oldModifiers.zip(nextModifiers).any { pair -> pair.first !== pair.second },
            )
        } catch (failure: Throwable) {
            val failures = FailureAccumulator(failure)
            removed.asReversed().forEach { modifier ->
                failures.addOptional(lifecycle.cleanupModifier(modifier))
            }
            created.asReversed().forEach { modifier ->
                if (retained.modifiers.contains(modifier).not()) {
                    failures.addOptional(lifecycle.cleanupModifier(modifier))
                }
            }
            failures.throwFirst()
        }
    }

    private fun reconcileOverlay(
        owner: RetainedNode,
        modifier: RetainedModifier,
        description: ModifierElement,
    ) {
        val content = (description as? RootOverlayModifierElement)?.content
        val previous = modifier.overlay
        if (content == null) {
            modifier.overlay = null
            previous?.let { lifecycle.cleanup(it)?.let { failure -> throw failure } }
        } else {
            val overlay = reconcileRoot(previous, content)
            modifier.overlay = overlay
            overlay.logicalParent = owner
            overlay.overlayOwner = modifier
            linkEntries(overlay)
            markInstalled(overlay)
        }
        if (previous !== modifier.overlay) dirtyTracker.structural(modifier)
    }

    private fun linkEntries(retained: RetainedNode) {
        retained.modifiers.forEachIndexed { index, modifier ->
            modifier.parent = if (0 < index) retained.modifiers[index - 1] else retained.overlayOwner ?: retained.logicalParent
            modifier.virtualChild = retained.modifiers.getOrNull(index + 1) ?: retained
        }
        retained.parent = retained.modifiers.lastOrNull() ?: retained.overlayOwner ?: retained.logicalParent
        retained.refreshTraversalSummary()
    }

    private fun reconcileChildren(
        parent: RetainedNode,
        descriptions: List<Element>,
        propagateSummary: Boolean = true,
    ) {
        val oldChildren = parent.children.toList()
        val keyed = HashMap<ElementKey<*>, RetainedNode>()
        oldChildren.forEach { oldChild ->
            val identity = oldChild.element.identity
            if (identity is ElementIdentity.Keyed) {
                keyed[identity.key] = oldChild
            }
        }
        val used = mutableSetOf<RetainedNode>()
        val nextChildren = ArrayList<RetainedNode>(descriptions.size)
        val newlyCreated = ArrayList<RetainedNode>()
        descriptions.forEachIndexed { index, childDescription ->
            val candidate = findCandidate(oldChildren, keyed, used, childDescription, index)
            if (candidate == null) {
                val created = createDetached(childDescription)
                newlyCreated.add(created)
                nextChildren.add(created)
            } else {
                used.add(candidate)
                updateInPlace(candidate, childDescription)
                candidate.logicalParent = parent
                linkEntries(candidate)
                nextChildren.add(candidate)
            }
        }
        val failures = FailureAccumulator()
        oldChildren.asReversed().forEach { oldChild ->
            if (used.contains(oldChild).not()) {
                failures.addOptional(lifecycle.cleanup(oldChild))
            }
        }
        if (failures.first != null) {
            newlyCreated.asReversed().forEach { created -> failures.addOptional(lifecycle.cleanup(created)) }
            newlyCreated.forEach(provisionalRoots::remove)
            failures.throwFirst()
        }
        val changed = sameChildren(oldChildren, nextChildren).not()
        parent.children.clear()
        parent.children.addAll(nextChildren)
        newlyCreated.forEach { created ->
            created.logicalParent = parent
            linkEntries(created)
            provisionalRoots.remove(created)
        }
        parent.refreshTraversalSummary(propagateSummary)
        if (changed) {
            dirtyTracker.structural(parent)
        }
    }

    private fun findCandidate(
        oldChildren: List<RetainedNode>,
        keyed: Map<ElementKey<*>, RetainedNode>,
        used: Set<RetainedNode>,
        description: Element,
        index: Int,
    ): RetainedNode? =
        when (val identity = description.identity) {
            ElementIdentity.Positional -> {
                val positional = oldChildren.getOrNull(index)
                val isAvailable = positional != null && used.contains(positional).not()
                val hasIdentity = positional?.element?.identity === ElementIdentity.Positional
                val hasType = positional?.element?.type === description.type
                if (isAvailable && hasIdentity && hasType) {
                    positional
                } else {
                    null
                }
            }

            is ElementIdentity.Keyed -> {
                val keyedCandidate = keyed[identity.key]
                if (keyedCandidate != null && used.contains(keyedCandidate).not() && keyedCandidate.element.type === description.type) {
                    keyedCandidate
                } else {
                    null
                }
            }
        }

    private fun isCompatible(
        retained: RetainedNode,
        description: Element,
    ): Boolean =
        retained.element.type === description.type &&
            when (val identity = description.identity) {
                ElementIdentity.Positional -> {
                    retained.element.identity === ElementIdentity.Positional
                }

                is ElementIdentity.Keyed -> {
                    retained.element.identity == identity
                }
            }

    private fun sameChildren(
        oldChildren: List<RetainedNode>,
        nextChildren: List<RetainedNode>,
    ): Boolean {
        if (oldChildren.size != nextChildren.size) {
            return false
        }
        var same = true
        oldChildren.forEachIndexed { index, oldChild ->
            if (oldChild !== nextChildren[index]) {
                same = false
            }
        }
        return same
    }

    private data class ModifierMask(
        val entry: RetainedModifier,
        val mask: DirtyMask,
    )

    private data class ModifierUpdate(
        val masks: List<ModifierMask>,
        val structural: Boolean,
    )
}

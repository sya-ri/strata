package dev.s7a.strata.runtime

import dev.s7a.strata.node.StateObserverNode
import dev.s7a.strata.runtime.platform.IdentityMap
import dev.s7a.strata.runtime.platform.identitySet
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.DerivedStateSource
import dev.s7a.strata.state.StateSource

/**
 * Tree-owned identity registry sharing source subscriptions across retained observation regions.
 * Owner-thread operations retain one binding per referenced source and one ordered source list per node.
 * External callbacks only enqueue into bindings; capture precedes every commit and terminal close releases all sources.
 */
@OptIn(InternalStrataRuntimeApi::class)
@Suppress("TooManyFunctions") // Subscription and dependency lifetimes must share one operation boundary.
internal class ObservedSourceRegistry : AutoCloseable {
    private val bindings = IdentityMap<StateSource<*>, ObservedSourceBinding>()
    private val owners = IdentityMap<StateObserverNode, List<StateSource<*>>>()
    private val unusedBindings = LinkedHashSet<ObservedSourceBinding>()
    private val acquiring: MutableSet<StateSource<*>> = identitySet()
    private var frameActive = false
    private var operationActive = false
    private var contentUpdates = false
    private val changed = ArrayDeque<ObservedSourceBinding>()
    private val notified: MutableSet<StateObserverNode> = identitySet()

    /**
     * Consumes the owner-thread scheduling signal without evaluating any content.
     */
    fun takeContentUpdates(): Boolean = contentUpdates.also { contentUpdates = false }

    /**
     * Retains temporarily unreferenced bindings during one owner-thread tree operation.
     */
    fun beginOperation() {
        check(operationActive.not()) { "An observation operation is already active." }
        operationActive = true
    }

    /**
     * Finishes an operation and releases unused sources unless an owning frame still needs their snapshots.
     * Every unused subscription is closed before return, with later cleanup failures suppressed on the first.
     */
    fun endOperation() {
        operationActive = false
        releaseUnused()
    }

    /**
     * Ends the owning frame's retention interval; the surrounding tree operation completes deferred cleanup.
     */
    fun finishFrame() {
        frameActive = false
        releaseUnused()
    }

    /**
     * Acquires newly referenced sources before releasing old ones and supplies the frame-consistent values.
     */
    fun synchronize(node: StateObserverNode) {
        val declaredSources = node.observedSources
        val previous = owners[node]
        if (previous != null && previous.size == declaredSources.size && previous.indices.all { previous[it] === declaredSources[it] }) return
        val sources = declaredSources.toList()
        sources.forEach { source ->
            acquire(source)
        }
        owners[node] = sources
        previous?.forEach { source -> checkNotNull(bindings[source]).consumers.remove(node) }
        sources.forEach { source -> checkNotNull(bindings[source]).consumers.add(node) }
        if (previous != null) release(previous)
        node.commitObservedValues(values(sources))
        contentUpdates = true
    }

    /**
     * Captures all current sources before arbitrary equality code or observer publication can run.
     */
    fun capture() {
        frameActive = true
        bindings.values.forEach(ObservedSourceBinding::capture)
    }

    /**
     * Commits every captured source before notifying any region; notifications never evaluate content.
     */
    fun commit() {
        bindings.values.forEach { binding ->
            if (binding.commit()) {
                changed.addLast(binding)
            }
        }
        if (changed.isEmpty()) return
        while (changed.isNotEmpty()) {
            val binding = changed.removeFirst()
            notified.addAll(binding.consumers)
            binding.dependents.forEach { dependent ->
                if (dependent.derive()) changed.addLast(dependent)
            }
        }
        notified.forEach { node ->
            node.commitObservedValues(values(checkNotNull(owners[node])))
        }
        if (notified.isNotEmpty()) contentUpdates = true
        notified.clear()
    }

    /**
     * Removes a node's references before user cleanup callbacks can run.
     * The current frame or operation may retain its last binding for a later replacement node.
     */
    fun remove(node: StateObserverNode) {
        owners.remove(node)?.let { sources ->
            sources.forEach { source -> checkNotNull(bindings[source]).consumers.remove(node) }
            release(sources)
        }
    }

    private fun acquire(source: StateSource<*>) {
        val existing = bindings[source]
        if (existing != null) {
            retain(existing)
            return
        }
        if (source !is DerivedStateSource<*>) {
            install(source, null)
            return
        }
        val missing = ArrayList<StateSource<*>>()
        try {
            var current: StateSource<*> = source
            while (current is DerivedStateSource<*> && bindings[current] == null) {
                check(acquiring.add(current)) { "Derived state dependencies must be acyclic." }
                missing.add(current)
                current = current.upstream
            }
            var upstream = bindings[current]?.also(::retain) ?: install(current, null)
            for (index in missing.indices.reversed()) {
                upstream = install(missing[index], upstream)
            }
        } finally {
            acquiring.clear()
        }
    }

    private fun install(
        source: StateSource<*>,
        upstream: ObservedSourceBinding?,
    ): ObservedSourceBinding {
        val binding =
            runCatching { ObservedSourceBinding(source, upstream) }
                .getOrElse { failure ->
                    if (upstream != null) releaseBinding(upstream)
                    throw failure
                }
        upstream?.dependents?.add(binding)
        bindings[source] = binding
        retain(binding)
        return binding
    }

    private fun retain(binding: ObservedSourceBinding) {
        binding.references += 1
        unusedBindings.remove(binding)
    }

    private fun values(sources: List<StateSource<*>>): List<Any?> = sources.map { source -> checkNotNull(bindings[source]).value }

    private fun release(sources: List<StateSource<*>>) {
        sources.forEach { source ->
            releaseBinding(checkNotNull(bindings[source]))
        }
        releaseUnused()
    }

    private fun releaseBinding(binding: ObservedSourceBinding) {
        binding.references -= 1
        if (binding.references == 0) unusedBindings.add(binding)
    }

    private fun releaseUnused() {
        if (frameActive || operationActive || unusedBindings.isEmpty()) return
        val failures = FailureAccumulator()
        while (unusedBindings.isNotEmpty()) {
            val binding = unusedBindings.first()
            unusedBindings.remove(binding)
            bindings.remove(binding.source)
            binding.upstream?.let { upstream ->
                upstream.dependents.remove(binding)
                releaseBinding(upstream)
            }
            failures.capture { binding.close() }
        }
        failures.throwIfPresent()
    }

    override fun close() {
        frameActive = false
        operationActive = false
        owners.clear()
        acquiring.clear()
        unusedBindings.clear()
        changed.clear()
        notified.clear()
        contentUpdates = false
        val closing = bindings.values
        bindings.clear()
        val failures = FailureAccumulator()
        closing.forEach { binding -> failures.capture { binding.close() } }
        failures.throwIfPresent()
    }
}

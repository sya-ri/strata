package dev.s7a.strata.state

import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Immutable projection descriptor; every ordinary subscription owns an independent delivery gate and upstream handle.
 * Retained runtimes use the derived capability to share upstream observations without subscribing to this adapter.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class MappedStateSource<T, R>(
    override val upstream: StateSource<T>,
    private val transform: (T) -> R,
) : DerivedStateSource<R> {
    @Suppress("UNCHECKED_CAST")
    override fun derive(value: Any?): R = transform(value as T)

    override fun subscribe(observer: (StateSnapshot<R>) -> Unit): StateSubscription<R> {
        val delivery = MappedStateDelivery(observer)
        val steps = ArrayList<MappedStateSource<*, *>>()
        var input: StateSource<*> = upstream
        while (input is MappedStateSource<*, *>) {
            steps.add(input)
            input = input.upstream
        }

        @Suppress("UNCHECKED_CAST")
        fun mapSnapshot(snapshot: StateSnapshot<*>): StateSnapshot<R> {
            var value = snapshot.value
            for (index in steps.indices.reversed()) value = steps[index].derive(value)
            return StateSnapshot(snapshot.revision, transform(value as T))
        }

        val subscription = input.subscribe { snapshot -> delivery.deliver(mapSnapshot(snapshot)) }
        return runCatching {
            val mapped = mapSnapshot(subscription.initialSnapshot)
            val closeUpstream = subscription.retainCloseAction()
            StateSubscription(mapped) {
                delivery.close()
                closeUpstream()
            }
        }.getOrElse { failure ->
            delivery.close()
            val cleanup = runCatching(subscription::close).exceptionOrNull()
            if (cleanup != null && cleanup !== failure) failure.addSuppressed(cleanup)
            throw failure
        }
    }
}

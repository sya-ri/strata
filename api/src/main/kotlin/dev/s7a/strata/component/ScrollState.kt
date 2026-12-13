package dev.s7a.strata.component

import dev.s7a.strata.internal.platform.currentOwner
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.jvm.JvmOverloads

/**
 * Caller-owned logical scroll position shared by viewports and independent scrollbars.
 *
 * Reads, writes, runtime observation, and subscription release are confined to the construction execution owner.
 * Area attachment publishes viewport and content geometry, while application calls may request positions before or after attachment.
 * Relative movement clamps to zero and saturates at the largest finite offset before measurement.
 * Each viewport clamps the shared offset to its own range without changing another viewport's dimensions.
 * [metrics] and independent scrollbars follow the greatest live range, preferring the first measured viewport on ties.
 * The initial request applies across the first measurements of the attached views, until an explicit movement supersedes it.
 * Removing the last measured viewport clears the geometry and retains the position for the next attachment.
 * The state owns no retained nodes and does not own its observers.
 *
 * @property dragScroll immutable content-drag policy; retain this state outside reevaluated content.
 * @param initialOffset initial non-negative finite logical displacement.
 */
public class ScrollState(
    public val dragScroll: DragScrollOptions,
    initialOffset: Double = 0.0,
) {
    /**
     * Creates navigation state with the standard touch-style content-drag policy.
     * Existing JVM constructor entry points remain available.
     */
    @JvmOverloads
    public constructor(initialOffset: Double = 0.0) : this(DragScrollOptions.Default, initialOffset)

    private val owner = currentOwner()
    private val observers = ComponentObservers<ScrollMetrics>()
    private var currentMetrics = ScrollMetrics(offset = validateOffset(initialOffset))
    private val viewports = linkedMapOf<Any, ScrollMetrics>()
    private val awaitingGeometry = mutableSetOf<Any>()
    private var pendingOffset: Double? = null
    private val sharedRange: ScrollMetrics
        get() {
            val offset = pendingOffset ?: currentMetrics.offset
            return viewports.values.maxByOrNull { it.maximumOffset }?.withOffset(offset) ?: ScrollMetrics(offset = offset)
        }

    /**
     * Current immutable geometry and position snapshot.
     */
    public val metrics: ScrollMetrics
        get() {
            checkOwner()
            return currentMetrics
        }

    /**
     * Moves by [delta] logical pixels and returns the resulting offset.
     *
     * Non-finite deltas are rejected without changing state.
     */
    public fun scrollBy(delta: Double): Double {
        checkOwner()
        require(delta.isFinite()) { "Scroll delta must be finite." }
        return setOffset(currentMetrics.offset + delta, origin = null)
    }

    /**
     * Moves to [offset] logical pixels and returns the clamped resulting offset.
     */
    public fun scrollTo(offset: Double): Double {
        checkOwner()
        return setOffset(validateOffset(offset), origin = null)
    }

    /**
     * Installs one independent observer and returns its owner-confined idempotent release handle.
     * Removal takes effect immediately, and additions wait for the next independent publication.
     * Feedback writes coalesce to the latest metrics and exclude their writers until delivery finishes.
     * Other live observers are attempted before the first callback failure is rethrown.
     */
    @InternalStrataRuntimeApi
    public fun observe(callback: (ScrollMetrics) -> Unit): ScrollStateObserver {
        checkOwner()
        val token = observers.add(callback)
        return ScrollStateObserver(
            token = token,
            release = {
                checkOwner()
                observers.remove(token)
                awaitingGeometry.remove(token)
                if (awaitingGeometry.isEmpty()) pendingOffset = null
                if (viewports.remove(token) != null) publish(sharedRange, null)
            },
        )
    }

    /**
     * Observes local offset changes after this viewport publishes its first geometry.
     * A sibling resize never invalidates an already measured viewport unless its own visible position changes.
     */
    @InternalStrataRuntimeApi
    public fun observeViewport(callback: (ScrollMetrics) -> Unit): ScrollStateObserver {
        lateinit var handle: ScrollStateObserver
        handle =
            observe { shared ->
                val previous = viewports[handle.token] ?: return@observe
                val local = previous.withOffset(shared.offset)
                if (local != previous) {
                    viewports[handle.token] = local
                    callback(local)
                }
            }
        awaitingGeometry.add(handle.token)
        return handle
    }

    /**
     * Returns the measured range and visible offset of one live viewport, or the shared position before first measure.
     */
    @InternalStrataRuntimeApi
    public fun metricsFor(origin: ScrollStateObserver): ScrollMetrics {
        checkOwner()
        check(origin.token in observers) { "Scroll geometry requires a live observer on this state." }
        return viewports[origin.token]?.withOffset(currentMetrics.offset) ?: currentMetrics
    }

    /**
     * Publishes measured geometry while suppressing feedback to the originating area observer.
     */
    @InternalStrataRuntimeApi
    public fun updateGeometry(
        viewportExtent: Int,
        contentExtent: Int,
        origin: ScrollStateObserver,
    ) {
        checkOwner()
        require(0 <= viewportExtent) { "Scroll viewport extent must be non-negative." }
        require(0 <= contentExtent) { "Scroll content extent must be non-negative." }
        check(origin.token in observers) { "Scroll geometry requires a live observer on this state." }
        val previous = viewports[origin.token]
        if (previous?.viewportExtent == viewportExtent && previous.contentExtent == contentExtent) return
        // The first measured pane may have the shortest range. Keep the pre-layout request for its siblings.
        awaitingGeometry.remove(origin.token)
        if (viewports.isEmpty()) pendingOffset = currentMetrics.offset
        val maximum = maxOf(0, contentExtent - viewportExtent).toDouble()
        val offset = (pendingOffset ?: currentMetrics.offset).coerceAtMost(maximum)
        viewports[origin.token] = ScrollMetrics(offset, viewportExtent, contentExtent)
        val next = sharedRange
        if (awaitingGeometry.isEmpty()) pendingOffset = null
        publish(next, origin.token)
    }

    /**
     * Moves from a runtime input handler while suppressing feedback to its originating node.
     */
    @InternalStrataRuntimeApi
    public fun scrollBy(
        delta: Double,
        origin: ScrollStateObserver,
    ): Double {
        checkOwner()
        require(delta.isFinite()) { "Scroll delta must be finite." }
        return setOffset(metricsFor(origin).offset + delta, origin.token)
    }

    /**
     * Moves from a runtime input handler while suppressing feedback to its originating node.
     */
    @InternalStrataRuntimeApi
    public fun scrollTo(
        offset: Double,
        origin: ScrollStateObserver,
    ): Double {
        checkOwner()
        return setOffset(validateOffset(offset), origin.token)
    }

    private fun setOffset(
        offset: Double,
        origin: Any?,
    ): Double {
        if (origin != null) check(origin in observers) { "Scrolling requires a live observer on this state." }
        val viewport = origin?.let(viewports::get)
        val maximum = viewport?.maximumOffset ?: if (viewports.isEmpty()) Double.MAX_VALUE else currentMetrics.maximumOffset
        val nextOffset = offset.coerceIn(0.0, maximum)
        if (origin != null && viewport != null) {
            // A short pane already at its end must not pull a longer pane back on a no-op.
            if (nextOffset == currentMetrics.offset.coerceAtMost(maximum)) return nextOffset
            viewports[origin] = viewport.copy(offset = nextOffset)
        }
        pendingOffset = null
        publish(currentMetrics.copy(offset = nextOffset), origin)
        return currentMetrics.offset.coerceAtMost(maximum)
    }

    private fun publish(
        next: ScrollMetrics,
        origin: Any?,
    ) {
        if (next == currentMetrics) return
        currentMetrics = next
        observers.publish(next, origin)
    }

    private fun checkOwner() {
        check(currentOwner() == owner) { "Scroll state requires its execution owner." }
    }

    private companion object {
        fun ScrollMetrics.withOffset(shared: Double): ScrollMetrics {
            val local = shared.coerceAtMost(maximumOffset)
            return if (offset == local) this else copy(offset = local)
        }

        fun validateOffset(value: Double): Double {
            require(value.isFinite() && 0.0 <= value) { "Scroll offset must be finite and non-negative." }
            return value
        }
    }
}

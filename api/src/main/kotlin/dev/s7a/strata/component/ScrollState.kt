package dev.s7a.strata.component

import dev.s7a.strata.internal.platform.currentOwner
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.jvm.JvmOverloads

/**
 * Caller-owned mutable position shared by a scroll area and zero or more independent scrollbars.
 *
 * Reads, writes, runtime observation, and subscription release are confined to the construction execution owner.
 * Area attachment publishes viewport and content geometry, while application calls may request positions before or after attachment.
 * Relative movement clamps to zero and saturates at the largest finite offset before measurement.
 * Once geometry is known, all movement is clamped to the content range.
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
    private var geometryKnown = false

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
            },
        )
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
        geometryKnown = true
        val maximum = maxOf(0, contentExtent - viewportExtent).toDouble()
        val next = ScrollMetrics(currentMetrics.offset.coerceAtMost(maximum), viewportExtent, contentExtent)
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
        return setOffset(currentMetrics.offset + delta, origin.token)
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
        val maximum = if (geometryKnown) currentMetrics.maximumOffset else Double.MAX_VALUE
        val nextOffset = offset.coerceIn(0.0, maximum)
        publish(currentMetrics.copy(offset = nextOffset), origin)
        return currentMetrics.offset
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
        fun validateOffset(value: Double): Double {
            require(value.isFinite() && 0.0 <= value) { "Scroll offset must be finite and non-negative." }
            return value
        }
    }
}

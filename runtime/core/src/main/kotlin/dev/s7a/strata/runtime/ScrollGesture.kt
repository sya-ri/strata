package dev.s7a.strata.runtime

import dev.s7a.strata.component.DragScrollOptions
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.node.HorizontalDragNode
import kotlin.math.abs

/**
 * Owns one deferred tap or vertical drag, releasing the original input candidates when scrolling starts.
 * Distances are converted from tree coordinates into viewport-local logical pixels.
 */
internal class ScrollGesture(
    val identity: Any,
    private val options: DragScrollOptions.Enabled,
    press: PointerEvent.Press,
    hits: List<PointerHit>,
    time: Long?,
    tapEnabled: Boolean,
) {
    private val horizontal = hits.first { it.acceptsPress }.entry.node is HorizontalDragNode
    private var phase: Phase = Phase.Pending(press, hits, time, tapEnabled)

    /**
     * Chooses vertical scrolling or horizontal capture after the local motion threshold, or keeps waiting.
     */
    fun drag(
        position: IntOffset,
        scale: Double,
        time: Long?,
    ): Drag? {
        return when (val current = phase) {
            is Phase.Pending -> {
                val dx = displacement(position.x.toDouble() - current.press.position.x, scale)
                val dy = displacement(position.y.toDouble() - current.press.position.y, scale)
                if (options.dragThreshold <= abs(dx) || options.dragThreshold <= abs(dy)) current.tapEnabled = false
                if (horizontal && options.dragThreshold <= abs(dx) && abs(dy) < abs(dx)) {
                    phase = Phase.Finished
                    return Drag.Horizontal(current.press, current.hits)
                }
                if (abs(dy) < options.dragThreshold) return null
                val velocity = Velocity(current.time)
                velocity.add(-dy, time)
                phase = Phase.Dragging(position, velocity)
                Drag.Scroll(-dy)
            }

            is Phase.Dragging -> {
                val delta = displacement(current.position.y.toDouble() - position.y, scale)
                current.position = position
                current.velocity.add(delta, time)
                Drag.Scroll(delta)
            }

            Phase.Finished -> {
                null
            }
        }
    }

    private fun displacement(
        pixels: Double,
        scale: Double,
    ): Double = (pixels / scale).coerceIn(-Int.MAX_VALUE.toDouble(), Int.MAX_VALUE.toDouble())

    /**
     * Finishes recognition without retaining the original press or item after release.
     */
    fun release(
        position: IntOffset,
        scale: Double,
        time: Long?,
        frameSeconds: Double,
    ): Release {
        val current = phase
        phase = Phase.Finished
        return when (current) {
            is Phase.Pending -> {
                val dx = abs(displacement(position.x.toDouble() - current.press.position.x, scale))
                val dy = abs(displacement(position.y.toDouble() - current.press.position.y, scale))
                if (current.tapEnabled && dx < options.dragThreshold && dy < options.dragThreshold) {
                    Release.Tap(current.press, current.hits)
                } else {
                    Release.Cancelled
                }
            }

            is Phase.Dragging -> {
                Release.Momentum(current.velocity.finish(time, frameSeconds))
            }

            Phase.Finished -> {
                Release.Cancelled
            }
        }
    }

    /**
     * Detects cleanup of an item whose press has not yet been delivered.
     */
    fun references(entry: RetainedEntry): Boolean = (phase as? Phase.Pending)?.hits?.any { it.entry === entry } == true

    /**
     * The winning drag recognizer for one pointer sequence.
     */
    sealed interface Drag {
        /**
         * A viewport-local vertical offset displacement.
         */
        data class Scroll(
            val delta: Double,
        ) : Drag

        /**
         * An explicit horizontal control whose original press can now be delivered.
         */
        data class Horizontal(
            val press: PointerEvent.Press,
            val hits: List<PointerHit>,
        ) : Drag
    }

    /**
     * The only work that may follow a matching release.
     */
    sealed interface Release {
        /**
         * A stationary tap whose input candidates must still match in dispatch order.
         */
        data class Tap(
            val press: PointerEvent.Press,
            val hits: List<PointerHit>,
        ) : Release

        /**
         * A released drag, carrying its bounded logical-pixel velocity per second.
         */
        data class Momentum(
            val velocity: Double,
        ) : Release

        /**
         * A moved or cancelled pointer sequence with no activation.
         */
        data object Cancelled : Release
    }

    private sealed interface Phase {
        class Pending(
            val press: PointerEvent.Press,
            val hits: List<PointerHit>,
            val time: Long?,
            var tapEnabled: Boolean,
        ) : Phase

        class Dragging(
            var position: IntOffset,
            val velocity: Velocity,
        ) : Phase

        data object Finished : Phase
    }

    private class Velocity(
        initialTime: Long?,
    ) {
        private var sampledAt = initialTime
        private var movedAt = initialTime
        private var distance = 0.0
        private var velocity = 0.0

        fun add(
            delta: Double,
            time: Long?,
        ) {
            if (delta == 0.0) return
            distance += delta
            movedAt = time
            val previous = sampledAt
            if (time != null && previous != null && previous < time) {
                velocity = distance / secondsBetween(previous, time)
                distance = 0.0
                sampledAt = time
            } else if (previous == null) {
                sampledAt = time
            }
        }

        fun finish(
            time: Long?,
            frameSeconds: Double,
        ): Double {
            val moved = movedAt ?: return 0.0
            val released = time ?: return 0.0
            if (released < moved) return 0.0
            if (MAXIMUM_RELEASE_PAUSE < secondsBetween(moved, released)) return 0.0
            val speed = if (distance != 0.0 && 0.0 < frameSeconds) distance / frameSeconds else velocity
            return speed.coerceIn(-MAXIMUM_VELOCITY, MAXIMUM_VELOCITY)
        }
    }

    private companion object {
        /**
         * Maximum pointer speed retained for kinetic scrolling, in logical pixels per second.
         */
        const val MAXIMUM_VELOCITY = 6_000.0

        /**
         * Seconds without pointer motion after which releasing cannot start a fling.
         */
        const val MAXIMUM_RELEASE_PAUSE = 0.1
    }
}

/**
 * Computes a frame-clock interval without narrowing opaque signed nanosecond timestamps.
 */
internal fun secondsBetween(
    start: Long,
    end: Long,
): Double =
    if (end < start) {
        -(start.toULong() - end.toULong()).toDouble() / 1_000_000_000.0
    } else {
        (end.toULong() - start.toULong()).toDouble() / 1_000_000_000.0
    }

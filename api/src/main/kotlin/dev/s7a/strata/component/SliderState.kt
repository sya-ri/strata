package dev.s7a.strata.component

import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.math.round

/**
 * Caller-owned owner-thread numeric state for one Slider.
 *
 * Values are finite, clamped to [SliderState.range], and quantized to [SliderState.steps] evenly spaced interior stops when steps are requested.
 * Distinct normalized writes synchronously invalidate attached retained observers.
 *
 * @param initialValue initial value normalized into [SliderState.range].
 * @property range finite increasing inclusive range.
 * @property steps number of evenly spaced selectable values excluding both endpoints.
 */
public class SliderState(
    initialValue: Double,
    public val range: ClosedFloatingPointRange<Double> = 0.0..1.0,
    public val steps: Int = 0,
) {
    private val observable: ObservableComponentState<Double>

    init {
        require(range.start.isFinite() && range.endInclusive.isFinite() && range.start < range.endInclusive) {
            "Slider range must have finite increasing endpoints."
        }
        require(0 <= steps) { "Slider steps must be non-negative." }
        observable = ObservableComponentState(normalize(initialValue), ::validateNormalized)
    }

    /**
     * Current normalized value.
     */
    public var value: Double
        get() = observable.get()
        set(value) {
            observable.set(normalize(value))
        }

    /**
     * Current zero-to-one fraction within [SliderState.range].
     */
    public val fraction: Double
        get() = fractionOf(value)

    /**
     * Moves to a finite fraction of the track, clamping to the endpoints before snapping to a selectable stop.
     * Input adapters can use this even when subtracting the finite endpoints would overflow.
     */
    @InternalStrataRuntimeApi
    public fun setFraction(fraction: Double) {
        require(fraction.isFinite()) { "Slider fraction must be finite." }
        observable.set(valueAt(fraction.coerceIn(0.0, 1.0)))
    }

    /**
     * Installs one privileged retained observer.
     */
    @InternalStrataRuntimeApi
    public fun observe(callback: (Double) -> Unit): ComponentStateSubscription = observable.observe(callback)

    private fun normalize(value: Double): Double {
        require(value.isFinite()) { "Slider value must be finite." }
        val clamped = value.coerceIn(range.start, range.endInclusive)
        return if (steps == 0) clamped else valueAt(fractionOf(clamped))
    }

    private fun fractionOf(value: Double): Double {
        val span = range.endInclusive - range.start
        if (span.isFinite()) return (value - range.start) / span
        // Only halve overflowing spans so subnormal ranges retain their precision.
        val start = range.start / 2.0
        return (value / 2.0 - start) / (range.endInclusive / 2.0 - start)
    }

    private fun valueAt(fraction: Double): Double {
        val intervals = steps.toDouble() + 1.0
        val stop = if (steps == 0) fraction else round(fraction * intervals) / intervals
        if (stop == 0.0) return range.start
        if (stop == 1.0) return range.endInclusive
        val span = range.endInclusive - range.start
        val value =
            if (span.isFinite()) {
                range.start + stop * span
            } else {
                range.start * (1.0 - stop) + range.endInclusive * stop
            }
        return value.coerceIn(range.start, range.endInclusive)
    }

    private fun validateNormalized(value: Double) {
        require(value.isFinite() && value in range) { "Slider value must remain inside its finite range." }
    }
}

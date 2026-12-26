@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.action.ActionDispatcher
import dev.s7a.strata.action.ComponentActions
import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.ComponentStateSubscription
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiSession

/**
 * A browser control borrows the component state and publishes only immutable values to DOM frames.
 * Normalized input updates state before dispatching the typed action.
 */
internal sealed class WebControl(
    val source: Any,
    val base: WebPresentation,
) {
    /**
     * Registers one independent invalidation until the source is replaced or the node disposed.
     */
    abstract fun observe(invalidate: () -> Unit): ComponentStateSubscription

    /**
     * Samples the live selection or value for paint and semantics.
     */
    abstract fun snapshot(): WebPresentation

    /**
     * Handles a focused key or its equivalent primary activation.
     */
    abstract fun press(
        key: KeyCode,
        session: UiSession,
        actions: ActionDispatcher,
    ): InputResult

    /**
     * Toggles the same state for keyboard, accessibility and pointer activation.
     */
    class Checkbox(
        private val state: CheckboxState,
        label: WebPresentation,
    ) : WebControl(state, label) {
        override fun observe(invalidate: () -> Unit): ComponentStateSubscription = state.observe { invalidate() }

        override fun snapshot(): WebPresentation = base.copy(checked = state.checked)

        override fun press(
            key: KeyCode,
            session: UiSession,
            actions: ActionDispatcher,
        ): InputResult {
            if (key != KeyCode.Space && key != KeyCode.Enter) return InputResult.Ignored
            actions.dispatch(session, ComponentActions.CheckedChange, state.toggle())
            return InputResult.Consumed
        }
    }

    /**
     * Keeps the resolved label order aligned with the immutable options of this source.
     */
    class Cycle(
        private val state: CycleButtonState<*>,
        private val options: List<WebPresentation>,
        val scrollEnabled: Boolean,
    ) : WebControl(state, options.first()) {
        override fun observe(invalidate: () -> Unit): ComponentStateSubscription = state.observe { invalidate() }

        override fun snapshot(): WebPresentation = options[state.values.indexOf(state.value)]

        override fun press(
            key: KeyCode,
            session: UiSession,
            actions: ActionDispatcher,
        ): InputResult {
            val next =
                when (key) {
                    KeyCode.Left -> state.previous()
                    KeyCode.Right, KeyCode.Space, KeyCode.Enter -> state.next()
                    else -> return InputResult.Ignored
                }
            actions.dispatch(session, ComponentActions.Cycle, next)
            return InputResult.Consumed
        }
    }

    /**
     * Converts keys and captured positions to fractions without subtracting the numeric endpoints.
     */
    class Slider(
        private val state: SliderState,
        label: WebPresentation,
    ) : WebControl(state, label) {
        override fun observe(invalidate: () -> Unit): ComponentStateSubscription = state.observe { invalidate() }

        override fun snapshot(): WebPresentation = base.copy(slider = WebPresentation.Slider(state.range.start, state.range.endInclusive, state.value, state.fraction))

        override fun press(
            key: KeyCode,
            session: UiSession,
            actions: ActionDispatcher,
        ): InputResult {
            val intervals = if (state.steps == 0) 100.0 else state.steps.toDouble() + 1.0
            val fraction =
                when (key) {
                    KeyCode.Left, KeyCode.Down -> state.fraction - 1.0 / intervals
                    KeyCode.Right, KeyCode.Up -> state.fraction + 1.0 / intervals
                    KeyCode.Home -> 0.0
                    KeyCode.End -> 1.0
                    else -> return InputResult.Ignored
                }
            move(fraction, session, actions)
            return InputResult.Consumed
        }

        /**
         * Emits one action only when snapping changes the selected value.
         */
        fun move(
            fraction: Double,
            session: UiSession,
            actions: ActionDispatcher,
        ) {
            val previous = state.value
            state.setFraction(fraction)
            val next = state.value
            if (previous != next) actions.dispatch(session, ComponentActions.SliderChange, next)
        }
    }
}

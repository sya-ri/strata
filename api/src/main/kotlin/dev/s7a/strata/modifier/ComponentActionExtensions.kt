package dev.s7a.strata.modifier

import dev.s7a.strata.action.ComponentActions
import dev.s7a.strata.action.ListLoadRequest
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.SelectionListState
import dev.s7a.strata.ui.UiSession
import kotlin.jvm.JvmName
import kotlin.reflect.typeOf

/**
 * Handles and consumes Checkbox selected-value changes.
 */
public fun Modifier.onCheckedChange(action: UiSession.(Boolean) -> Unit): Modifier =
    onRemoteComponentAction(ComponentActions.CheckedChange) { value ->
        action(value)
    }

/**
 * Handles and consumes Slider numeric-value changes.
 */
public fun Modifier.onSliderChange(action: UiSession.(Double) -> Unit): Modifier =
    onRemoteComponentAction(ComponentActions.SliderChange) { value ->
        action(value)
    }

/**
 * Consumes CycleButton changes whose runtime value matches [T]. Other handlers may receive mismatches.
 * For parameterized values or generic forwarding use the state overload. Erased concrete type arguments install no handler.
 */
@JvmName("onCycleTyped")
public inline fun <reified T : Any> Modifier.onCycle(noinline action: UiSession.(T) -> Unit): Modifier {
    if (typeOf<T>().arguments.any { it.type != null }) return this
    return onRemoteComponentAction(ComponentActions.Cycle, accepts = { it is T }, action = action)
}

/**
 * Consumes changes only from [state], preserving its exact value type across generic wrappers and shared modifiers.
 */
public fun <T : Any> Modifier.onCycle(
    state: CycleButtonState<T>,
    action: UiSession.(T) -> Unit,
): Modifier = onRemoteComponentAction(ComponentActions.Cycle, source = state, action = action)

/**
 * Consumes SelectionList changes whose runtime key matches [K]. Other handlers may receive mismatches.
 * For parameterized keys or generic forwarding use the state overload. Erased concrete type arguments install no handler.
 */
@JvmName("onSelectionChangeTyped")
public inline fun <reified K : Any> Modifier.onSelectionChange(noinline action: UiSession.(K) -> Unit): Modifier {
    if (typeOf<K>().arguments.any { it.type != null }) return this
    return onRemoteComponentAction(ComponentActions.SelectionChange, accepts = { it is K }, action = action)
}

/**
 * Consumes changes only from [state], preserving its exact row key type through generic wrappers.
 */
public fun <K : Any> Modifier.onSelectionChange(
    state: SelectionListState<K>,
    action: UiSession.(K) -> Unit,
): Modifier = onRemoteComponentAction(ComponentActions.SelectionChange, source = state, action = action)

/**
 * Handles and consumes demand for rows before a virtual list's loaded window.
 */
public fun Modifier.onLeadingItemsRequested(action: UiSession.(ListLoadRequest) -> Unit): Modifier =
    onRemoteComponentAction(ComponentActions.LeadingItemsRequested) { request ->
        action(request)
    }

/**
 * Handles and consumes demand for rows after a virtual list's loaded window.
 */
public fun Modifier.onTrailingItemsRequested(action: UiSession.(ListLoadRequest) -> Unit): Modifier =
    onRemoteComponentAction(ComponentActions.TrailingItemsRequested) { request ->
        action(request)
    }

/**
 * Keeps the original erased JVM descriptor for already compiled handlers.
 * Only recompiled clients supply runtime type evidence.
 */
@Deprecated("Recompile against onCycle with a concrete type or its state overload.", level = DeprecationLevel.HIDDEN)
@Suppress("unused") // Existing JVM bytecode links to this name without a Kotlin source reference.
@JvmName("onCycle")
internal fun <T : Any> Modifier.legacyOnCycle(action: UiSession.(T) -> Unit): Modifier = onRemoteComponentAction(ComponentActions.Cycle, action = action)

/**
 * Keeps the original erased JVM descriptor for already compiled handlers.
 * Only recompiled clients supply runtime type evidence.
 */
@Deprecated("Recompile against onSelectionChange with a concrete type or its state overload.", level = DeprecationLevel.HIDDEN)
@Suppress("unused") // Existing JVM bytecode links to this name without a Kotlin source reference.
@JvmName("onSelectionChange")
internal fun <K : Any> Modifier.legacyOnSelectionChange(action: UiSession.(K) -> Unit): Modifier = onRemoteComponentAction(ComponentActions.SelectionChange, action = action)

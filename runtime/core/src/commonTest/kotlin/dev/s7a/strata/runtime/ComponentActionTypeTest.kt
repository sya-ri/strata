@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.action.ActionResult
import dev.s7a.strata.action.ComponentActions
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.SelectionListState
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.actionDispatcher
import dev.s7a.strata.modifier.actionDispatcherFor
import dev.s7a.strata.modifier.onCycle
import dev.s7a.strata.modifier.onSelectionChange
import dev.s7a.strata.runtime.spi.RuntimeUiController
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiPresentation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/**
 * Exercises both action families at the erased dispatch boundary on JVM and JavaScript.
 */
internal class ComponentActionTypeTest {
    private val session = RuntimeUiController(UiPresentation.Screen, apply = {}, close = {})

    @Test
    fun incompatibleHandlersDoNotConsumeOrInvokeTheWrongType() {
        val seen = mutableListOf<Any>()
        val actions =
            Modifier
                .onCycle<Number> { seen.add(it) }
                .onCycle<String> { error("Incorrect cycle type") }
                .onSelectionChange<String> { seen.add(it) }
                .onSelectionChange<Int> { error("Incorrect key type") }
                .actionDispatcher()
        assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.Cycle, 3))
        assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.SelectionChange, "row"))
        assertEquals(ActionResult.Ignored, actions.dispatch(session, ComponentActions.SelectionChange, false))
        assertEquals(listOf<Any>(3, "row"), seen)
    }

    @Test
    fun parameterizedTypesRequireTheMatchingOwnerAndSupportGenericForwarding() {
        val options = listOf(listOf(1), listOf(2))
        val cycle = CycleButtonState(options)
        val selection = SelectionListState<List<Int>>()
        val seen = mutableListOf<List<Int>>()
        val modifier =
            Modifier
                .onCycle<List<String>> { error("Erased argument") }
                .onSelectionChange<List<String>> { error("Erased argument") }
                .onCycle(cycle) { seen.add(it) }
                .onSelectionChange(selection) { seen.add(it) }
        val different = modifier.actionDispatcherFor(CycleButtonState(options))
        assertEquals(ActionResult.Ignored, different.dispatch(session, ComponentActions.Cycle, options.first()))
        assertEquals(ActionResult.Ignored, modifier.actionDispatcher().dispatch(session, ComponentActions.SelectionChange, options.first()))
        assertEquals(ActionResult.Consumed, modifier.actionDispatcherFor(cycle).dispatch(session, ComponentActions.Cycle, cycle.next()))
        assertEquals(ActionResult.Consumed, modifier.actionDispatcherFor(selection).dispatch(session, ComponentActions.SelectionChange, options.first()))
        assertEquals(listOf(options.last(), options.first()), seen)
    }

    @Test
    fun aReadOnlyKotlinCollectionSkipsMutableHandlersEvenWithTheSameRuntimeClass() {
        val seen = mutableListOf<String>()
        val actions =
            Modifier
                .onCycle<List<*>> { seen.add("read") }
                .onCycle<MutableList<*>> { seen.add("write") }
                .onSelectionChange<MutableMap<*, *>> { seen.add("map") }
                .actionDispatcher()
        assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.Cycle, emptyList<Int>()))
        assertEquals(ActionResult.Ignored, actions.dispatch(session, ComponentActions.SelectionChange, emptyMap<Int, Int>()))
        assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.Cycle, mutableListOf<Int>()))
        assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.SelectionChange, mutableMapOf<Int, Int>()))
        assertEquals(listOf("read", "write", "map"), seen)
    }

    @Test
    fun fractionalAndOversizedValuesReachAnOuterNumericHandlerWithoutNarrowing() {
        val seen = mutableListOf<Number>()
        val fallback =
            Modifier
                .onCycle<Number> { seen.add(it) }
                .onSelectionChange<Number> { seen.add(it) }
        val actions =
            fallback
                .onCycle<Int> { error("Not a signed integer") }
                .onSelectionChange<Byte> { error("Outside the byte range") }
                .actionDispatcher()
        val values = listOf(3.5, Int.MAX_VALUE.toDouble() + 1.0, Int.MIN_VALUE.toDouble() - 1.0)
        for (value in values) assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.Cycle, value))
        for (key in listOf(128, -129)) assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.SelectionChange, key))
        val narrow =
            fallback
                .onCycle<Short> { error("Outside the short range") }
                .onSelectionChange<Float> { error("Beyond the finite float range") }
                .actionDispatcher()
        assertEquals(ActionResult.Consumed, narrow.dispatch(session, ComponentActions.Cycle, 32_768))
        for (key in listOf(Double.MAX_VALUE, Double.MIN_VALUE)) {
            assertEquals(ActionResult.Consumed, narrow.dispatch(session, ComponentActions.SelectionChange, key))
        }
        assertEquals(values + listOf<Number>(128, -129, 32_768, Double.MAX_VALUE, Double.MIN_VALUE), seen)
    }

    @Test
    fun primitiveHandlersKeepTheirOwnBoundariesAndRejectNonFiniteIntegerInput() {
        val seen = mutableListOf<Number>()
        val actions =
            Modifier
                .onCycle<Int> { seen.add(it) }
                .onSelectionChange<Short> { seen.add(it) }
                .actionDispatcher()
        for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertEquals(ActionResult.Ignored, actions.dispatch(session, ComponentActions.Cycle, value))
            assertEquals(ActionResult.Ignored, actions.dispatch(session, ComponentActions.SelectionChange, value))
        }
        assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.Cycle, Int.MIN_VALUE))
        assertEquals(ActionResult.Consumed, actions.dispatch(session, ComponentActions.SelectionChange, Short.MAX_VALUE))
        val narrow =
            Modifier
                .onCycle<Byte> { seen.add(it) }
                .onSelectionChange<Float> { seen.add(it) }
                .actionDispatcher()
        assertEquals(ActionResult.Consumed, narrow.dispatch(session, ComponentActions.Cycle, Byte.MIN_VALUE))
        for (key in listOf(Float.MAX_VALUE, Float.MIN_VALUE, 0f)) {
            assertEquals(ActionResult.Consumed, narrow.dispatch(session, ComponentActions.SelectionChange, key))
        }
        assertEquals(listOf<Number>(Int.MIN_VALUE, Short.MAX_VALUE, Byte.MIN_VALUE, Float.MAX_VALUE, Float.MIN_VALUE, 0f), seen)
    }

    @Test
    fun handlerFailuresAreNeverClassifiedAsTypeMismatches() {
        val failure = ClassCastException("callback")
        val actions = Modifier.onCycle<Int> { throw failure }.actionDispatcher()
        assertSame(failure, assertFailsWith<ClassCastException> { actions.dispatch(session, ComponentActions.Cycle, 1) })
    }
}

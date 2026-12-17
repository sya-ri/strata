package dev.s7a.strata.detekt

import dev.detekt.api.Config
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Exercises resolved types and conservative forwarding against the compiled public DSL.
 */
internal class IncompatibleComponentActionTest {
    @Test
    fun checksAliasesAppendedChainsNamedArgumentsAndKeysIndependentOfRows() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                IncompatibleComponentAction(Config.empty),
                """
                import dev.s7a.strata.action.ActionResult
                import dev.s7a.strata.action.ComponentActions
                import dev.s7a.strata.component.*
                import dev.s7a.strata.component.CycleButton as Choose
                import dev.s7a.strata.geometry.IntSize
                import dev.s7a.strata.modifier.*
                import dev.s7a.strata.modifier.onCycle as change
                fun UiScope.invalid(cycle: CycleButtonState<Int>, selection: SelectionListState<Int>, generic: CycleButtonState<List<Int>>) {
                    val bad = Modifier.change<String> { }
                    val chain = bad.padding(2)
                    Choose(state = cycle, modifier = chain)
                    Choose(cycle, modifier = bad.onAction(ComponentActions.SelectionChange) { ActionResult.Consumed })
                    Choose(cycle, 33, true, Modifier.then(Modifier.change<Boolean> { }))
                    Choose(generic, modifier = Modifier.change<List<Int>> { })
                    SelectionList(listOf("row"), { it.length }, selection, IntSize(16, 20), 10,
                        modifier = Modifier.onSelectionChange<String> { }) { Text(it) }
                }
                """.trimIndent().let(AuthoringRuleFixture::publicSnippet),
            )
        assertEquals(5, findings.size)
    }

    @Test
    fun preservesPossibleFallbacksInPartiallyResolvedChains() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                IncompatibleComponentAction(Config.empty),
                """
                import dev.s7a.strata.action.ActionResult
                import dev.s7a.strata.action.ComponentActions
                import dev.s7a.strata.component.*
                import dev.s7a.strata.geometry.IntSize
                import dev.s7a.strata.modifier.*
                fun fallback() = Modifier.onCycle<Int> { }
                fun UiScope.choices(state: CycleButtonState<Int>, extra: Modifier, flag: Boolean) {
                    val other = Modifier.onCycle<String> { }
                    val branch = if (flag) fallback() else Modifier.onCycle<Number> { }
                    CycleButton(state, modifier = extra.onCycle<String> { })
                    CycleButton(state, modifier = fallback().then(other))
                    CycleButton(state, modifier = other.then(branch))
                    CycleButton(state, modifier = other.onAction(ComponentActions.Cycle) { ActionResult.Consumed })
                }
                fun UiScope.rows(selection: SelectionListState<Int>) {
                    val chain = Modifier.onSelectionChange<String> { }
                        .onAction(ComponentActions.SelectionChange) { ActionResult.Consumed }
                    SelectionList(listOf("row"), { it.length }, selection, IntSize(16, 20), 10, modifier = chain) { Text(it) }
                }
                """.trimIndent().let(AuthoringRuleFixture::publicSnippet),
            )
        assertEquals(0, findings.size)
    }

    @Test
    fun acceptsCompatibleHandlersAndSkipsUnknownFlowsAndUnrelatedNames() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                IncompatibleComponentAction(Config.empty),
                """
                import dev.s7a.strata.component.*
                import dev.s7a.strata.modifier.*
                import dev.s7a.strata.modifier.onCycle as change
                fun <T> Modifier.onCycle(block: (T) -> Unit) = this
                fun custom(modifier: Modifier) = Modifier
                fun <T : Any> UiScope.checkGeneric(state: CycleButtonState<T>) {
                    CycleButton(state, modifier = Modifier.change(state) { })
                }
                fun UiScope.valid(cycle: CycleButtonState<Int>, generic: CycleButtonState<List<Int>>, condition: Boolean) {
                    val fallback = Modifier.change<Number> { }.change<String> { }
                    CycleButton(cycle, modifier = fallback)
                    CycleButton(cycle, modifier = Modifier.onCycle<String> { })
                    CycleButton(cycle, modifier = custom(Modifier.change<String> { }))
                    CycleButton(cycle, modifier = if (condition) Modifier else Modifier.change<String> { })
                    CycleButton(generic, modifier = Modifier.change(generic) { })
                    CycleButton(generic, modifier = Modifier.change<List<*>> { })
                }
                """.trimIndent().let(AuthoringRuleFixture::publicSnippet),
            )
        assertEquals(0, findings.size)
    }
}

package dev.s7a.strata.detekt

import dev.detekt.api.Config
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Verifies direct layout ownership using the compiled DSL and typed key constructors.
 */
internal class DuplicateSiblingKeyTest {
    @Test
    fun checksRepeatedLiteralKeysAcrossKindsAndResolvedAliases() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                DuplicateSiblingKey(Config.empty),
                """
                import dev.s7a.strata.component.*
                import dev.s7a.strata.component.Row as Line
                import dev.s7a.strata.element.ElementKey as Id
                import dev.s7a.strata.modifier.Modifier
                private const val TITLE = "title"
                fun UiScope.screen() {
                    val key = Id(TITLE)
                    Line {
                        Text("One", key = key)
                        Button("Two", key = Id("title"))
                        Spacer(Modifier, key)
                    }
                    Grid(columns = 2, content = {
                        Spacer(key = Id(2 + 3))
                        Column(key = Id(5)) {}
                    })
                }
                """.trimIndent(),
            )
        assertEquals(3, findings.size)
    }

    @Test
    fun leavesIndependentParentsDynamicKeysAndAlternativeBranchesAlone() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                DuplicateSiblingKey(Config.empty),
                """
                import dev.s7a.strata.component.*
                import dev.s7a.strata.element.ElementKey
                fun UiScope.custom(key: ElementKey<String>) { Text("own") }
                fun UiScope.screen(condition: Boolean, id: String) {
                    val key = ElementKey("title")
                    Stack {
                        Row { Text("One", key = key) }
                        Row { Button("Two", key = key) }
                    }
                    FlowRow {
                        Spacer(key = ElementKey(1L))
                        Spacer(key = ElementKey(1))
                        Spacer(key = ElementKey(id))
                        Spacer(key = ElementKey("title"))
                    }
                    Column {
                        if (condition) Text("One", key = key) else Text("Two", key = key)
                    }
                    Row {
                        custom(key)
                        Text("One", key = key)
                    }
                }
                """.trimIndent(),
            )
        assertEquals(0, findings.size, findings.map { it.message }.toString())
    }
}

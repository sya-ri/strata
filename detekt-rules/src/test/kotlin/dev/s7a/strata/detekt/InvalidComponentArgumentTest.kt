package dev.s7a.strata.detekt

import dev.detekt.api.Config
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Uses real public overloads and both positive and negative constant evaluations.
 */
internal class InvalidComponentArgumentTest {
    @Test
    fun checksOnlyConstantsOfResolvedCallableAndParameterPairs() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                InvalidComponentArgument(Config.empty),
                """
                import dev.s7a.strata.component.*
                import dev.s7a.strata.component.Button as Action
                import dev.s7a.strata.geometry.IntSize
                import dev.s7a.strata.modifier.*
                import dev.s7a.strata.modifier.widthIn as constrain
                private const val ZERO = 1 - 1
                fun UiScope.invalid(virtual: VirtualListState<Int>, text: TextFieldState) {
                    Action("Apply", ZERO)
                    Grid(columns = 0) {}
                    Row(spacing = -2) { Text("weighted", modifier = Modifier.weight(0f)) }
                    VirtualList(listOf(1), { it }, virtual, rowHeight = 0) { Text("item") }
                    TextField(text, IntSize(1, 0))
                    Text("Tiny", modifier = Modifier.constrain(max = 4, min = 5).padding(-1))
                    Modifier.tooltip("title", delayMillis = -1)
                    Modifier.containerBackground(rows = 7)
                    SliderState(0.5, steps = -1)
                    TextAreaViewport.Lines(width = 2, lines = 0)
                    Slots.activeMenu(-2)
                    TiledImageCachePolicy(maxEntries = 0)
                    PanZoomState(minimumZoom = 4.0, maximumZoom = 3.0)
                }
                """.trimIndent(),
            )
        assertEquals(15, findings.size, findings.map { it.message }.toString())
    }

    @Test
    fun checksResolvedSliderRangesListPositionsAndOmittedZoomLimits() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                InvalidComponentArgument(Config.empty),
                """
                import dev.s7a.strata.component.PanZoomState
                import dev.s7a.strata.component.SliderState as Slider
                import dev.s7a.strata.component.VirtualListState
                private const val edge = 1.5
                fun inputs(zoom: Double, index: Int, range: ClosedFloatingPointRange<Double>) {
                    Slider(1.0, edge..edge)
                    Slider(range = 2.0..1.0, initialValue = 0.0)
                    Slider(0.0, 0.0..Double.POSITIVE_INFINITY)
                    VirtualListState<String>(initialIndex = -1)
                    PanZoomState(minimumZoom = 2.0)
                    PanZoomState(initialZoom = 0.5)
                    PanZoomState(initialZoom = 65.0)
                    PanZoomState(maximumZoom = 0.5)

                    Slider(5.0, 0.0..1.0)
                    Slider(1.0, -Double.MAX_VALUE..Double.MAX_VALUE)
                    Slider(0.0, range)
                    VirtualListState<String>(initialIndex = index)
                    VirtualListState<String>(initialIndex = 0)
                    PanZoomState(minimumZoom = 0.5, initialZoom = 0.5)
                    PanZoomState(initialZoom = zoom, minimumZoom = 2.0)
                    PanZoomState(initialZoom = 65.0, maximumZoom = zoom)
                    PanZoomState(initialZoom = 0.5, minimumZoom = zoom)
                }
                fun customRange(range: ClosedFloatingPointRange<Double>) {
                    operator fun Double.rangeTo(other: Double) = range
                    Slider(0.0, 2.0..1.0)
                }
                """.trimIndent(),
            )
        assertEquals((6..13).toList(), findings.map { it.entity.location.source.line })
    }

    @Test
    fun directInsetsKeepTheirCheckedTotals() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                InvalidComponentArgument(Config.empty),
                """
                import dev.s7a.strata.geometry.Insets
                fun insets() {
                    Insets(left = Int.MAX_VALUE, right = 1)
                    Insets.symmetric(horizontal = Int.MAX_VALUE, vertical = 0)
                    Insets.all(Int.MAX_VALUE)
                    Insets(left = Int.MAX_VALUE, bottom = Int.MAX_VALUE)
                }
                """.trimIndent(),
            )
        assertEquals(3, findings.size, findings.map { it.message }.toString())
    }

    @Test
    fun distinguishesKnownInvalidResourcesAndTextFromDynamicArguments() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                InvalidComponentArgument(Config.empty),
                """
                import dev.s7a.strata.component.TextFieldState
                import dev.s7a.strata.component.TextAreaState
                import dev.s7a.strata.resource.ResourceId as Asset
                import dev.s7a.strata.text.UiText
                private const val badPath = "icons/../arrow"
                fun checkValues(path: String, length: Int) {
                    Asset("Example", path)
                    Asset(path = badPath, namespace = "example")
                    Asset("example", "icons//arrow")
                    UiText.Translated("  ")
                    TextFieldState("one\ntwo")
                    TextFieldState(maxLength = 1, initialValue = "🙂")
                    TextAreaState("a\r\nb", maxLength = 2)
                    TextAreaState("§")
                    TextFieldState("123456789012345678901234567890123")

                    Asset("example", "icons/.../arrow_1.png")
                    Asset("example", path)
                    Asset.createOrNull("Invalid", "/")
                    UiText.Translated(path)
                    TextAreaState("a\r\nb", maxLength = 3)
                    TextFieldState("🙂", maxLength = 2)
                    TextFieldState("123456789012345678901234567890123", length)
                    TextFieldState(path, 2)
                }
                """.trimIndent(),
            )
        assertEquals(9, findings.size, findings.map { it.message }.toString())
    }

    @Test
    fun diagnosesOnlyProvableCycleFailures() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                InvalidComponentArgument(Config.empty),
                """
                import dev.s7a.strata.component.CycleButtonState as Options
                import kotlin.collections.listOf as choices
                fun options(value: Int, dynamic: List<String>) {
                    Options<Int>(emptyList())
                    Options(choices("a", "a"))
                    Options(initialValue = 3, values = choices(1, 2))
                    Options(choices(value, 2))
                    Options(choices(1, 2), value)
                    Options(dynamic)
                    Options(choices(2, 3), 3)
                }
                """.trimIndent(),
            )
        assertEquals(3, findings.size, findings.map { it.message }.toString())
    }

    @Test
    fun acceptsTightAllocationsSharedStateDynamicValuesAndCustomCalls() {
        val findings =
            AuthoringRuleFixture.analyzePublic(
                InvalidComponentArgument(Config.empty),
                """
                import dev.s7a.strata.component.*
                import dev.s7a.strata.geometry.IntSize
                import dev.s7a.strata.modifier.*
                import dev.s7a.strata.text.TextLayout
                fun Button(width: Int) {}
                fun UiScope.valid(width: Int, shared: TextFieldState, slider: SliderState) {
                    Row(modifier = Modifier.width(0)) {
                        Text("allocation", layout = TextLayout.SingleLine, modifier = Modifier.size(1, 0))
                        TextField(shared, IntSize(1, 1))
                        TextField(shared, modifier = Modifier.sizeIn(maxWidth = 0))
                    }
                    Slider("x", slider, width = 1, modifier = Modifier.tooltip("x", Long.MAX_VALUE))
                    Button(-1)
                    CycleButton(CycleButtonState(listOf(0)), width = width)
                    ProgressBar(-1.0)
                    Modifier.padding(left = Int.MAX_VALUE, top = Int.MAX_VALUE)
                    Modifier.padding(Int.MAX_VALUE)
                    Modifier.padding(horizontal = Int.MAX_VALUE, vertical = Int.MAX_VALUE)
                    Modifier.padding(left = Int.MAX_VALUE, right = Int.MAX_VALUE)
                    Modifier.containerBackground(6)
                }
                """.trimIndent(),
            )
        assertEquals(0, findings.size, findings.map { it.message }.toString())
    }
}

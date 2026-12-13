@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.integration.external

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.FlowRow
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.element.Element
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.runtime.TreeState
import dev.s7a.strata.runtime.UiTree
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Verifies saturated natural sizes, continued input and descendant-first cleanup after extreme placement.
 */
internal class LayoutArithmeticIntegrationTest {
    @Test
    fun unboundedLinearNaturalSizeSaturatesOnEachAxis() {
        listOf(ArithmeticAxis.Horizontal, ArithmeticAxis.Vertical).forEach { axis ->
            assertSaturatedLayout(axis)
        }
    }

    @Test
    fun flowRowBoundsNaturalExtentsAndSpacing() {
        assertSaturatedLayout(ArithmeticAxis.FlowWidth)
        assertSaturatedLayout(ArithmeticAxis.FlowHeight, Constraints(maxWidth = 1))
        assertSaturatedLayout(ArithmeticAxis.FlowHorizontalSpacing)
        assertSaturatedLayout(ArithmeticAxis.FlowVerticalSpacing, Constraints(maxWidth = 1))
    }

    private fun assertSaturatedLayout(
        axis: ArithmeticAxis,
        constraints: Constraints = Constraints(),
    ) {
        val probe = ExternalProbe()
        val tree = UiTree()
        tree.update(buildArithmeticRoot(axis, probe))
        val firstNode = requireNotNull(probe.componentNodes[ExternalNodeId.Child])
        val secondNode = requireNotNull(probe.componentNodes[ExternalNodeId.Modifier])

        val expected =
            when (axis) {
                ArithmeticAxis.FlowHeight, ArithmeticAxis.FlowVerticalSpacing -> IntSize(1, Int.MAX_VALUE)
                ArithmeticAxis.FlowHorizontalSpacing -> IntSize(Int.MAX_VALUE, 1)
                else -> IntSize(Int.MAX_VALUE, Int.MAX_VALUE)
            }
        assertEquals(expected, tree.measure(constraints))
        assertEquals(
            listOf(ExternalNodeId.Child, ExternalNodeId.Modifier),
            probe.componentMeasureOrder,
        )
        assertEquals(1, firstNode.measures)
        assertEquals(1, secondNode.measures)
        tree.layout()
        assertEquals(1, tree.paint().size)
        assertEquals(2, tree.semantics().size)
        assertEquals(InputResult.Consumed, tree.dispatchPointer(PointerEvent.Press(IntOffset.Zero, PointerButton.Primary)))
        assertEquals(1, firstNode.presses)
        assertEquals(0, secondNode.presses)
        firstNode.invalidateForTest(DirtyPhase.Paint)
        assertEquals(expected, tree.measure(constraints))
        tree.layout()
        assertEquals(1, tree.paint().size)
        assertEquals(TreeState.Active, tree.state)
        tree.close()
        assertEquals(
            listOf(
                ExternalLifecycleEvent.Attach(ExternalNodeId.Child),
                ExternalLifecycleEvent.Attach(ExternalNodeId.Modifier),
                ExternalLifecycleEvent.Detach(ExternalNodeId.Modifier),
                ExternalLifecycleEvent.Dispose(ExternalNodeId.Modifier),
                ExternalLifecycleEvent.Detach(ExternalNodeId.Child),
                ExternalLifecycleEvent.Dispose(ExternalNodeId.Child),
            ),
            probe.lifecycle,
        )
        val lifecycleAfterClose = probe.lifecycle.toList()
        assertEquals(TreeState.Closed, tree.state)
        tree.close()
        assertEquals(lifecycleAfterClose, probe.lifecycle)
        assertThrows<IllegalStateException> { firstNode.invalidateForTest(DirtyPhase.Paint) }
        assertThrows<IllegalStateException> { secondNode.invalidateForTest(DirtyPhase.Paint) }
    }

    private fun buildArithmeticRoot(
        axis: ArithmeticAxis,
        probe: ExternalProbe,
    ): Element =
        when (axis) {
            ArithmeticAxis.Horizontal -> {
                evaluateComponentTree {
                    Row {
                        hugeChildren(probe).forEach(::element)
                    }
                }
            }

            ArithmeticAxis.Vertical -> {
                evaluateComponentTree {
                    Column {
                        hugeChildren(probe).forEach(::element)
                    }
                }
            }

            ArithmeticAxis.FlowWidth, ArithmeticAxis.FlowHeight -> {
                evaluateComponentTree {
                    FlowRow {
                        hugeChildren(probe).forEach(::element)
                    }
                }
            }

            ArithmeticAxis.FlowHorizontalSpacing, ArithmeticAxis.FlowVerticalSpacing -> {
                evaluateComponentTree {
                    FlowRow(horizontalSpacing = Int.MAX_VALUE, verticalSpacing = Int.MAX_VALUE) {
                        element(ExternalElement(probe = probe, width = 1, height = 1, nodeId = ExternalNodeId.Child))
                        element(ExternalElement(probe = probe, width = 1, height = 1, nodeId = ExternalNodeId.Modifier))
                    }
                }
            }
        }

    private fun hugeChildren(probe: ExternalProbe): List<ExternalElement> =
        listOf(
            ExternalElement(
                probe = probe,
                width = Int.MAX_VALUE,
                height = Int.MAX_VALUE,
                nodeId = ExternalNodeId.Child,
            ),
            ExternalElement(
                probe = probe,
                width = Int.MAX_VALUE,
                height = Int.MAX_VALUE,
                nodeId = ExternalNodeId.Modifier,
            ),
        )

    private sealed interface ArithmeticAxis {
        data object Horizontal : ArithmeticAxis

        data object Vertical : ArithmeticAxis

        data object FlowWidth : ArithmeticAxis

        data object FlowHeight : ArithmeticAxis

        data object FlowHorizontalSpacing : ArithmeticAxis

        data object FlowVerticalSpacing : ArithmeticAxis
    }
}

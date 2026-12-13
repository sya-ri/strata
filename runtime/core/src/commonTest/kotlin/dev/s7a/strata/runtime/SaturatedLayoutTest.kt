@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.FlowRow
import dev.s7a.strata.component.Grid
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onPress
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.semantics
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies layout, draw and hit behavior after wide extent calculations on both platforms.
 */
internal class SaturatedLayoutTest {
    @Test
    fun oversizedGapDoesNotWrapLaterSiblingsIntoTheHitRegion() {
        val wide = IntSize(Int.MAX_VALUE, 2)
        val tall = IntSize(2, Int.MAX_VALUE)
        verify(wide) { Row(spacing = Int.MAX_VALUE) { children() } }
        verify(tall) { Column(spacing = Int.MAX_VALUE) { children() } }
        verify(wide) { Grid(columns = 3, horizontalSpacing = Int.MAX_VALUE) { children() } }
        verify(tall) { Grid(columns = 1, verticalSpacing = Int.MAX_VALUE) { children() } }
        verify(wide) { FlowRow(horizontalSpacing = Int.MAX_VALUE) { children() } }
        verify(tall, Constraints(maxWidth = 2)) { FlowRow(verticalSpacing = Int.MAX_VALUE) { children() } }
    }

    @Test
    fun paddingKeepsARepresentableLeadingEdgeAndRespectsParentLimits() {
        UiTree().use { tree ->
            tree.update(
                evaluateComponentTree {
                    Spacer(
                        Modifier
                            .padding(Int.MAX_VALUE)
                            .padding(1)
                            .size(2, 2)
                            .background(ink),
                    )
                },
            )
            assertEquals(IntSize(Int.MAX_VALUE, Int.MAX_VALUE), tree.measure(Constraints()))
            tree.layout()
            assertTrue(tree.paint().isEmpty())
            assertEquals(IntSize(5, 6), tree.measure(Constraints.fixed(5, 6)))
            tree.layout()
            assertTrue(tree.paint().isEmpty())
            tree.update(evaluateComponentTree { Spacer(Modifier.padding(1).size(2, 2).background(ink)) })
            assertEquals(IntSize(4, 4), tree.measure(Constraints()))
            tree.layout()
            assertEquals(DrawCommand.FillRectangle(IntRect(1, 1, 3, 3), ink), tree.paint().single())
        }
    }

    private var pressed = -1
    private val ink = ArgbColor(-1)

    private fun UiScope.children() {
        repeat(3) { index ->
            Spacer(
                Modifier
                    .size(2, 2)
                    .background(ink)
                    .semantics(Semantics(label = UiText.Literal(index.toString())))
                    .onPress { pressed = index },
            )
        }
    }

    private fun verify(
        size: IntSize,
        constraints: Constraints = Constraints(),
        content: UiScope.() -> Unit,
    ) {
        pressed = -1
        createRuntimeUiSession { evaluateComponentTree(content) }.use { session ->
            session.attach()
            val frame = session.frame(constraints)
            assertEquals(size, frame.size)
            assertEquals(DrawCommand.FillRectangle(IntRect(0, 0, 2, 2), ink), frame.drawCommands.single())
            val last = frame.semantics.last().bounds
            assertTrue(last.width == 0 || last.height == 0)
            assertEquals(InputResult.Consumed, session.dispatchPointer(PointerEvent.Press(IntOffset.Zero, PointerButton.Primary)))
            assertEquals(0, pressed)
        }
    }
}

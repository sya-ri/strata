@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.FocusTargetNode
import dev.s7a.strata.node.Node
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.runtime.spi.RuntimeFocusPaintNode
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Exercises presentation on a retained owner whose acceptance and placement change independently.
 */
internal class FocusPaintTest {
    @Test
    fun focusChangesRepaintOnceAndAnUnplacedOwnerCannotReuseItsOldHighlight() {
        val probe = Probe()
        val owner =
            RetainedNode(Description(probe), probe, null).apply {
                measuredSize = IntSize(4, 4)
                bounds = IntRect(0, 0, 4, 4)
                placed = true
            }
        val input = FocusedInputPipeline()
        val paint = PaintPipeline(OwnerGuard(), input)
        val tab = KeyboardEvent.Press(KeyCode.Tab, 0)
        paint.paint(owner)
        input.dispatchKeyboard(owner, tab)
        paint.paint(owner)
        input.layoutCommitted(owner)
        paint.paint(owner)
        assertEquals(listOf(false, true), probe.paints)
        probe.acceptsFocus = false
        input.layoutCommitted(owner)
        paint.paint(owner)
        probe.acceptsFocus = true
        input.layoutCommitted(owner)
        paint.paint(owner)
        assertEquals(listOf(false, true, false, true), probe.paints)
        owner.placed = false
        input.layoutCommitted(owner)
        owner.placed = true
        input.layoutCommitted(owner)
        paint.paint(owner)
        input.dispatchKeyboard(owner, tab)
        paint.paint(owner)
        input.clear()
        paint.paint(owner)
        assertEquals(listOf(false, true, false, true, false, true, false), probe.paints)
    }

    private class Description(
        val probe: Probe,
    ) : Element(ElementIdentity.Positional, TYPE) {
        companion object {
            val TYPE =
                ElementType(
                    Description::class,
                    Probe::class,
                    validateLocal = {},
                    createNode = { it.probe },
                    updateNode = { _, _, _ -> DirtyMask.None },
                )
        }
    }

    private class Probe :
        Node(),
        FocusTargetNode,
        RuntimeFocusPaintNode {
        val paints = mutableListOf<Boolean>()
        override var acceptsFocus: Boolean = true

        override fun onFocusChanged(focused: Boolean) = Unit

        override fun paint(
            scope: PaintScope,
            focused: Boolean,
        ) {
            paints += focused
        }
    }
}

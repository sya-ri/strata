package dev.s7a.strata.runtime.web

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.LayoutScope
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.LayoutNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.Node
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.PointerHitTestNode
import dev.s7a.strata.node.PointerHoverNode
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Displays a portable item in the slot's inset allocation. Web has no native menu transactions.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class WebSlotElement(
    val highlightable: Boolean,
    item: Element?,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional, TYPE, children = listOfNotNull(item), modifier = modifier) {
    private class Retained(
        var highlightable: Boolean,
    ) : Node(),
        MeasureNode,
        LayoutNode,
        PaintNode,
        PointerHitTestNode,
        PointerHoverNode {
        private var hovered = false
        private var bounds = IntRect(0, 0, 0, 0)

        override fun acceptsPointer(
            localPosition: IntOffset,
            integerTranslation: Boolean,
        ): Boolean = localPosition in bounds

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            val size = constraints.constrain(IntSize(18, 18))
            val width = minOf(size.width, 18)
            val height = minOf(size.height, 18)
            val x = (size.width - width) / 2
            val y = (size.height - height) / 2
            bounds = IntRect(x, y, x + width, y + height)
            if (scope.childCount == 1) {
                scope.measureChild(0, Constraints.fixed((size.width - 2).coerceIn(0, 16), (size.height - 2).coerceIn(0, 16)))
            }
            return size
        }

        override fun layout(scope: LayoutScope) {
            if (scope.childCount == 1) {
                val item = scope.measuredChildSize(0)
                scope.placeChild(0, IntOffset((scope.size.width - item.width) / 2, (scope.size.height - item.height) / 2))
            }
        }

        override fun onPointerHover(hovered: Boolean) {
            if (this.hovered == hovered) return
            this.hovered = hovered
            if (highlightable) invalidate(DirtyMask.of(DirtyPhase.Paint))
        }

        override fun paint(scope: PaintScope) {
            if (bounds.width == 0 || bounds.height == 0) return
            val color = if (highlightable && hovered) ArgbColor(0xFFE8E8E8.toInt()) else ArgbColor(0xFF454545.toInt())
            scope.fillRectangle(bounds, color)
            if (2 < bounds.width && 2 < bounds.height) {
                scope.fillRectangle(IntRect(bounds.left + 1, bounds.top + 1, bounds.right - 1, bounds.bottom - 1), ArgbColor(0xFF868686.toInt()))
            }
        }
    }

    private companion object {
        private val TYPE =
            ElementType(
                elementClass = WebSlotElement::class,
                nodeClass = Retained::class,
                validateLocal = {},
                createNode = { Retained(it.highlightable) },
                updateNode = { previous, current, node ->
                    node.highlightable = current.highlightable
                    if (previous.highlightable == current.highlightable) DirtyMask.None else DirtyMask.of(DirtyPhase.Paint)
                },
            )
    }
}

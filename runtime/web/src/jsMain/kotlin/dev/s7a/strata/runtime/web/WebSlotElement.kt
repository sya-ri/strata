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
        PointerHoverNode {
        private var hovered = false

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            val size = constraints.constrain(IntSize(18, 18))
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
            this.hovered = hovered
            if (highlightable) invalidate(DirtyMask.of(DirtyPhase.Paint))
        }

        override fun paint(scope: PaintScope) {
            val width = minOf(scope.size.width, 18)
            val height = minOf(scope.size.height, 18)
            if (width == 0 || height == 0) return
            val x = (scope.size.width - width) / 2
            val y = (scope.size.height - height) / 2
            val color = if (highlightable && hovered) ArgbColor(0xFFE8E8E8.toInt()) else ArgbColor(0xFF454545.toInt())
            scope.fillRectangle(IntRect(x, y, x + width, y + height), color)
            if (2 < width && 2 < height) {
                scope.fillRectangle(IntRect(x + 1, y + 1, x + width - 1, y + height - 1), ArgbColor(0xFF868686.toInt()))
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

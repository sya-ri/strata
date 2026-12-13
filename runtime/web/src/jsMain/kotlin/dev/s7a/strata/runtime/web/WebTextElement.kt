@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.SemanticsNode
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.semantics.SemanticsScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.UiText
import kotlinx.browser.document
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import kotlin.math.ceil
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Bounded multiline native text measured with the same prepared browser font used for paint.
 */
internal class WebTextElement(
    val text: String,
    val font: String,
    val lineHeight: Int,
    val style: TextStyle,
    val layout: TextLayout.Multiline,
    val runtime: WebComponentRuntime,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional, TYPE, modifier = modifier) {
    /**
     * Holds only this node's current line plan and presentation identity.
     */
    private class Node(
        private var element: WebTextElement,
    ) : RetainedNode(),
        MeasureNode,
        PaintNode,
        SemanticsNode {
        private val identity = element.runtime.allocateIdentity()
        private var visible = ""

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            val canvas = document.createElement("canvas") as HTMLCanvasElement
            val context = checkNotNull(canvas.getContext("2d") as? CanvasRenderingContext2D)
            context.font = element.font

            fun width(text: String): Int = ceil(context.measureText(text).width).toInt()
            val spacing = element.layout.lineSpacing
            val stride = element.lineHeight.toLong() + spacing
            val capacity = if (constraints.maxHeight == 0) 0 else 1 + (constraints.maxHeight - 1) / stride
            val count = minOf(element.layout.maxLines.toLong(), capacity)
            val shown = WebTextLines(element.layout, constraints.maxWidth, ::width).visible(element.text, count.toInt())
            visible = shown.joinToString("\n")
            val height = (shown.size * stride - spacing).coerceIn(0L, Int.MAX_VALUE.toLong())
            return constraints.constrain(IntSize(shown.maxOfOrNull(::width) ?: 0, height.toInt()))
        }

        override fun paint(scope: PaintScope) {
            if (scope.size.width == 0 || scope.size.height == 0) return
            val spacing = if ('\n' in visible) element.layout.lineSpacing else 0
            val label =
                WebPresentation(
                    identity,
                    WebPresentation.Kind.Text,
                    visible,
                    true,
                    element.style,
                    font = element.font,
                    lineHeight = element.lineHeight,
                    lineSpacing = spacing,
                )
            scope.drawPlatform(label, IntRect(0, 0, scope.size.width, scope.size.height))
        }

        override fun semantics(scope: SemanticsScope) {
            scope.emit(Semantics(label = UiText.Literal(element.text), role = SemanticsRole.Text))
        }

        /**
         * Invalidates the current line plan on any reconciled presentation change.
         */
        fun update(current: WebTextElement): DirtyMask {
            element = current
            return DirtyMask.of(DirtyPhase.Measure, DirtyPhase.Paint, DirtyPhase.Semantics)
        }
    }

    private companion object {
        val TYPE = ElementType(WebTextElement::class, Node::class, { _ -> }, ::Node, { _, current, node -> node.update(current) })
    }
}

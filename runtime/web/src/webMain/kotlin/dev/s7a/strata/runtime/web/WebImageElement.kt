package dev.s7a.strata.runtime.web

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Immutable image region with an optional hat layer for normalized skins.
 */
internal class WebImageElement(
    val image: DrawImage,
    val region: IntRect,
    val size: IntSize,
    val layers: Layers,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional, TYPE, modifier = modifier) {
    /**
     * Selects complete image sampling or a centered square skin presentation.
     */
    enum class Layers {
        Image,
        Face,
        FaceWithHat,
    }

    /**
     * Retains only the current source and requested geometry.
     */
    private class Node(
        private var element: WebImageElement,
    ) : RetainedNode(),
        MeasureNode,
        PaintNode {
        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize = constraints.constrain(element.size)

        override fun paint(scope: PaintScope) {
            if (scope.size.width == 0 || scope.size.height == 0) return
            val size = scope.size
            if (element.layers == Layers.Image) {
                val region = element.region
                if (region.left < 0 || region.top < 0) return
                if (element.image.size.width < region.right || element.image.size.height < region.bottom) return
                if (region.right.toFloat() <= region.left.toFloat() || region.bottom.toFloat() <= region.top.toFloat()) return
                val target = FloatRect(0f, 0f, size.width.toFloat(), size.height.toFloat())
                scope.sampledImage(element.image, element.region.source(), target, alphaCutoff = 0f)
                return
            }
            val extent = minOf(size.width, size.height)
            val left = (size.width - extent) / 2
            val top = (size.height - extent) / 2
            val target = FloatRect(left.toFloat(), top.toFloat(), (left + extent).toFloat(), (top + extent).toFloat())
            scope.paintHeadLayer(element.region, target, extent)
            if (element.layers == Layers.FaceWithHat) scope.paintHeadLayer(IntRect(40, 8, 48, 16), target, extent)
        }

        private fun PaintScope.paintHeadLayer(
            region: IntRect,
            target: FloatRect,
            extent: Int,
        ) {
            if (extent % 8 == 0 || MAX_FILTERED_HEAD_EXTENT < extent) {
                sampledImage(element.image, region.source(), target, alphaCutoff = 0f)
            } else {
                val filtered = sampleWebHeadRegion(element.image, region, extent)
                sampledImage(filtered, FloatRect(0f, 0f, extent.toFloat(), extent.toFloat()), target, alphaCutoff = 0f)
            }
        }

        private fun IntRect.source(): FloatRect = FloatRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

        /**
         * Applies the current source without retaining historical pixels.
         */
        fun update(current: WebImageElement): DirtyMask {
            val previous = element
            element = current
            return when {
                previous.size != current.size -> DirtyMask.of(DirtyPhase.Measure)
                previous.image !== current.image || previous.region != current.region || previous.layers != current.layers -> DirtyMask.of(DirtyPhase.Paint)
                else -> DirtyMask.None
            }
        }
    }

    private companion object {
        val TYPE = ElementType(WebImageElement::class, Node::class, { _ -> }, ::Node, { _, current, node -> node.update(current) })
    }
}

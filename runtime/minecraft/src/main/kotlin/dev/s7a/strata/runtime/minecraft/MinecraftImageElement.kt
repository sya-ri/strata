package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.toSamplingRectOrNull
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Internal immutable description for one nearest-sampled image component.
 *
 * @param image immutable source pixels retained without a copy.
 * @param sourceRegion requested source rectangle retained by value.
 * @param destinationSize preferred logical component extent.
 * @param modifier active behavior applied to the component.
 * @param key optional stable sibling identity.
 */
private class MinecraftImageElement private constructor(
    private val image: DrawImage,
    private val sourceRegion: IntRect,
    private val destinationSize: IntSize,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        modifier = modifier,
    ) {
    /**
     * Retained image node that stretches the requested region to the allocation.
     *
     * @param image initial immutable source pixels.
     * @param sourceRegion initial source rectangle.
     * @param destinationSize initial preferred logical extent.
     */
    private class Node(
        private var image: DrawImage,
        private var sourceRegion: IntRect,
        private var destinationSize: IntSize,
    ) : RetainedNode(),
        MeasureNode,
        PaintNode {
        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize = constraints.constrain(destinationSize)

        @OptIn(InternalStrataRuntimeApi::class)
        override fun paint(scope: PaintScope) {
            if (scope.size.width == 0 || scope.size.height == 0) return
            if (sourceRegion.left < 0 || sourceRegion.top < 0) return
            if (image.size.width < sourceRegion.right || image.size.height < sourceRegion.bottom) return
            if (sourceRegion.width == 0 || sourceRegion.height == 0) return
            val source = sourceRegion.toSamplingRectOrNull(allowInset = false)
            if (source == null) {
                scope.blitImage(image, sourceRegion, IntRect(0, 0, scope.size.width, scope.size.height))
                return
            }
            scope.sampledImage(
                image = image,
                source = source,
                localDestination =
                    FloatRect(
                        0f,
                        0f,
                        scope.size.width.toFloat(),
                        scope.size.height.toFloat(),
                    ),
                alphaCutoff = 0f,
            )
        }

        /**
         * Replaces retained image and size values after reconciliation.
         *
         * @param element incoming immutable description.
         * @return Measure for size changes, Paint for pixel-only changes, or no dirty phase for equality.
         */
        fun update(element: MinecraftImageElement): DirtyMask {
            val sizeChanged = destinationSize != element.destinationSize
            val imageChanged = image != element.image || sourceRegion != element.sourceRegion
            destinationSize = element.destinationSize
            image = element.image
            sourceRegion = element.sourceRegion
            return when {
                sizeChanged -> DirtyMask.of(DirtyPhase.Measure)
                imageChanged -> DirtyMask.of(DirtyPhase.Paint)
                else -> DirtyMask.None
            }
        }
    }

    /**
     * Owns the private element token and construction bridge.
     */
    companion object {
        private val TYPE: ElementType<MinecraftImageElement, Node> =
            ElementType(
                elementClass = MinecraftImageElement::class,
                nodeClass = Node::class,
                validateLocal = {},
                createNode = { element -> Node(element.image, element.sourceRegion, element.destinationSize) },
                updateNode = { _, current, node -> node.update(current) },
            )

        /**
         * Creates one private image description.
         *
         * @param image immutable source pixels.
         * @param sourceRegion requested source rectangle.
         * @param destinationSize preferred logical component size.
         * @param modifier active component behavior.
         * @param key optional stable sibling identity.
         * @return one retained image description.
         */
        @JvmSynthetic
        fun create(
            image: DrawImage,
            sourceRegion: IntRect,
            destinationSize: IntSize,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = MinecraftImageElement(image, sourceRegion, destinationSize, modifier, key)
    }
}

/**
 * Creates one internal image description through its private retained implementation.
 *
 * @param image immutable source pixels.
 * @param sourceRegion requested source rectangle.
 * @param destinationSize preferred logical component size.
 * @param modifier active component behavior.
 * @param key optional stable sibling identity.
 * @return one retained image description.
 */
@JvmSynthetic
internal fun createMinecraftImageElement(
    image: DrawImage,
    sourceRegion: IntRect,
    destinationSize: IntSize,
    modifier: Modifier,
    key: ElementKey<*>?,
): Element = MinecraftImageElement.create(image, sourceRegion, destinationSize, modifier, key)

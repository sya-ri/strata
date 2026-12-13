@file:OptIn(InternalStrataRuntimeApi::class)
@file:Suppress("LongParameterList")

package dev.s7a.strata.component

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.geometry.exactDoubleCenterOrNull
import dev.s7a.strata.geometry.hasExactlyRepresentableDoubleEdges
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.layout.LayoutScope
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.layout.SpacerElement
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.size
import dev.s7a.strata.node.ClipChildrenNode
import dev.s7a.strata.node.DeclarationProjectionNode
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.LayoutNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.SessionAttachmentNode
import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.projection.DeclarationProjection
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.math.roundToLong
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Internal immutable description for one tiled raster viewport and its content-positioned overlays.
 *
 * The first private child owns tile observations and paint commands, while the remaining logical children are application overlays.
 * Keeping those retained nodes separate prevents overlay-only reconciliation from invalidating tile paint.
 *
 * @param source externally owned immutable source identity.
 * @param bounds source bounds snapshotted during declaration.
 * @param levels immutable source level snapshot.
 * @param state caller-owned transform.
 * @param destinationSize preferred viewport extent.
 * @param fit base fit policy.
 * @param modifier active behavior around the viewport.
 * @param key optional stable sibling identity.
 * @param children retained tile layer followed by direct fixed-size overlay descriptions.
 */
internal class TiledImageElement private constructor(
    private val source: Any,
    private val bounds: LongRect,
    private val levels: List<TiledImageLevel>,
    private val state: PanZoomState,
    private val destinationSize: IntSize,
    private val fit: PanZoomFit,
    modifier: Modifier,
    key: ElementKey<*>?,
    children: List<Element>,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        children = children,
        modifier = modifier,
    ) {
    /**
     * Retained clipped overlay layout and publisher of local viewport geometry.
     *
     * @param bounds initial source content bounds.
     * @param state initial caller-owned transform.
     * @param destinationSize initial preferred viewport size.
     * @param fit initial fit policy.
     */
    @Suppress("TooManyFunctions") // Geometry ownership, lifecycle, projection, and layout share one retained viewport.
    private class Node(
        private var source: Any,
        private var bounds: LongRect,
        private var levels: List<TiledImageLevel>,
        private var state: PanZoomState?,
        private var destinationSize: IntSize,
        private var fit: PanZoomFit,
    ) : RetainedNode(),
        MeasureNode,
        LayoutNode,
        ClipChildrenNode,
        SessionAttachmentNode,
        DeclarationProjectionNode {
        private var allocation = destinationSize
        private var active: Boolean = false
        private var observer: PanZoomStateObserver? = null

        override fun prepareDeclaration() {
            checkNotNull(state).updateGeometry(bounds, destinationSize, fit, checkNotNull(observer))
        }

        override val declarationProjection: DeclarationProjection<*>
            get() =
                DeclarationProjection(BuiltinProjection.TiledImage.type, this) { node, scope ->
                    ProjectionValue.Sequence(TiledImageProjectionFields.encode(node.bounds, node.levels, checkNotNull(node.state), node.destinationSize, scope) + ProjectionValue.Integer(node.fit.ordinal.toLong()))
                }

        override fun attach() {
            sessionAttached()
        }

        override fun sessionAttached() {
            if (active) return
            active = true
            observer = observeState(checkNotNull(state))
            invalidate(DirtyMask.of(DirtyPhase.Measure))
        }

        override fun sessionDetached() {
            active = false
            val previous = observer
            observer = null
            previous?.close()
        }

        override fun detach() {
            sessionDetached()
        }

        override fun dispose() {
            state = null
            sessionDetached()
        }

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            allocation = constraints.constrain(destinationSize)
            check(1 <= scope.childCount) { "Tiled image requires its retained tile layer." }
            val transform = checkNotNull(state)
            val origin = checkNotNull(observer)
            if (allocation.width == 0 || allocation.height == 0) {
                transform.collapse(origin)
            } else {
                transform.updateGeometry(bounds, allocation, fit, origin)
            }
            scope.measureChild(0, Constraints.fixed(allocation.width, allocation.height))
            val overlayConstraints = Constraints(maxWidth = allocation.width, maxHeight = allocation.height)
            for (index in 1 until scope.childCount) {
                scope.measureChild(index, overlayConstraints)
            }
            return allocation
        }

        override fun layout(scope: LayoutScope) {
            check(1 <= scope.childCount) { "Tiled image requires its measured tile layer." }
            scope.placeChild(0, IntOffset.Zero)
            if (allocation.width == 0 || allocation.height == 0) return
            val currentState = checkNotNull(state)
            val metrics = currentState.forViewport(bounds, allocation, fit)
            for (index in 1 until scope.childCount) {
                val placement =
                    checkNotNull(scope.childParentData(index, TiledImageContentParentData.KEY)) {
                        "Every tiled image overlay must use atContentPosition."
                    }
                val local = currentState.contentToLocal(placement.position, metrics)
                val childSize = scope.measuredChildSize(index)
                scope.placeChild(index, alignedOffset(local, childSize, placement.alignment))
            }
        }

        /**
         * Applies viewport geometry and state changes after reconciliation.
         *
         * @param current incoming immutable description.
         * @return measurement invalidation for geometry or state changes, otherwise no invalidation.
         */
        fun update(current: TiledImageElement): DirtyMask {
            val sourceChanged = source !== current.source
            val geometryChanged =
                bounds != current.bounds ||
                    levels != current.levels ||
                    destinationSize != current.destinationSize ||
                    fit != current.fit
            val stateChanged = state !== current.state
            source = current.source
            bounds = current.bounds
            levels = current.levels
            destinationSize = current.destinationSize
            fit = current.fit
            if (stateChanged) {
                val previous = observer
                observer = null
                state = current.state
                previous?.close()
                if (active) observer = observeState(current.state)
            }
            return if (sourceChanged || geometryChanged || stateChanged) DirtyMask.of(DirtyPhase.Measure) else DirtyMask.None
        }

        private fun observeState(observed: PanZoomState): PanZoomStateObserver =
            observed.observe {
                if (acceptsObservedChanges.not()) return@observe
                invalidate(DirtyMask.of(DirtyPhase.Layout))
            }

        private fun alignedOffset(
            anchor: DoubleOffset,
            childSize: IntSize,
            alignment: Alignment,
        ): IntOffset {
            val x =
                when (alignment.horizontalAlignment) {
                    HorizontalAlignment.Start -> anchor.x
                    HorizontalAlignment.Center -> anchor.x - childSize.width / 2.0
                    HorizontalAlignment.End -> anchor.x - childSize.width.toDouble()
                }
            val y =
                when (alignment.verticalAlignment) {
                    VerticalAlignment.Top -> anchor.y
                    VerticalAlignment.Center -> anchor.y - childSize.height / 2.0
                    VerticalAlignment.Bottom -> anchor.y - childSize.height.toDouble()
                }
            return IntOffset(
                saturateOutsideViewport(x, childSize.width, allocation.width),
                saturateOutsideViewport(y, childSize.height, allocation.height),
            )
        }

        private fun saturateOutsideViewport(
            value: Double,
            childExtent: Int,
            viewportExtent: Int,
        ): Int {
            val minimum = -childExtent.toDouble()
            if (value <= minimum) return -childExtent
            if (viewportExtent.toDouble() <= value) return viewportExtent
            return value.roundToLong().toInt()
        }
    }

    /**
     * Stable component type and declaration boundary.
     */
    internal companion object {
        private val TYPE: ElementType<TiledImageElement, Node> =
            ElementType(
                elementClass = TiledImageElement::class,
                nodeClass = Node::class,
                validateLocal = { element -> validateGeometry(element.bounds, element.levels, element.destinationSize) },
                createNode = { element ->
                    Node(element.source, element.bounds, element.levels, element.state, element.destinationSize, element.fit)
                },
                updateNode = { _, current, node -> node.update(current) },
            )

        /**
         * Snapshots and validates one source geometry before constructing retained descriptions.
         *
         * @param source externally owned immutable source generation.
         * @param state caller-owned transform.
         * @param destinationSize preferred viewport extent.
         * @param fit base fit policy.
         * @param cachePolicy bounded working-set policy.
         * @param modifier active viewport behavior.
         * @param key optional stable sibling identity.
         * @param overlays immutable direct overlay snapshot.
         * @return one immutable tiled-image element or a transparent allocation for unusable source geometry.
         */
        internal fun create(
            source: TiledImageSource,
            state: PanZoomState,
            destinationSize: IntSize,
            fit: PanZoomFit,
            cachePolicy: TiledImageCachePolicy,
            modifier: Modifier,
            key: ElementKey<*>?,
            overlays: List<Element>,
        ): Element {
            val bounds = source.bounds
            val levels = source.levels.toList()
            if (canPresent(bounds, levels, destinationSize).not()) {
                return SpacerElement(key, modifier.size(destinationSize.width, destinationSize.height))
            }
            return TiledImageElement(
                source,
                bounds,
                levels,
                state,
                destinationSize,
                fit,
                modifier,
                key,
                listOf(TiledImageTileLayerElement(source, bounds, levels, state, destinationSize, cachePolicy, fit)) + overlays,
            )
        }

        /**
         * Reuses the ordinary clipped viewport and overlay layout with an independently projected tile child.
         */
        internal fun projected(
            sourceIdentity: Any,
            bounds: LongRect,
            levels: List<TiledImageLevel>,
            state: PanZoomState,
            size: IntSize,
            fit: PanZoomFit,
            modifier: Modifier,
            key: ElementKey<*>?,
            children: List<Element>,
        ): Element {
            validateGeometry(bounds, levels, size)
            val layer = requireNotNull(children.firstOrNull() as? TiledImageTileLayerElement) { "A projected tiled image requires its tile layer." }
            val projected = listOf(layer.forViewport(bounds, levels, state, size, fit)) + children.drop(1)
            return TiledImageElement(sourceIdentity, bounds, levels, state, size, fit, modifier, key, projected)
        }

        /**
         * Validates the complete immutable source geometry without attaching a viewport or requesting tiles.
         */
        internal fun validateGeometry(
            bounds: LongRect,
            levels: List<TiledImageLevel>,
            destinationSize: IntSize,
        ) {
            require(0 < destinationSize.width && 0 < destinationSize.height) { "Tiled image viewport dimensions must be positive." }
            require(0L < bounds.width && 0L < bounds.height) { "Tiled image content bounds must be positive." }
            require(bounds.hasExactlyRepresentableDoubleEdges() && bounds.exactDoubleCenterOrNull() != null) {
                "Tiled image bound edges and midpoint must be exactly representable in the double coordinate space."
            }
            require(levels.isEmpty().not()) { "Tiled image sources require at least one level." }
            var previous: TiledImageLevel? = null
            levels.forEach { level ->
                val previousLevel = previous
                if (previousLevel != null) {
                    require(previousLevel.contentUnitsPerPixel < level.contentUnitsPerPixel) {
                        "Tiled image levels must be ordered from finest to coarsest."
                    }
                    val previousWidth = contentWidth(previousLevel)
                    val previousHeight = contentHeight(previousLevel)
                    val currentWidth = contentWidth(level)
                    val currentHeight = contentHeight(level)
                    require(previousWidth <= currentWidth && currentWidth % previousWidth == 0L) {
                        "Coarser tiled image widths must be aligned multiples of finer widths."
                    }
                    require(previousHeight <= currentHeight && currentHeight % previousHeight == 0L) {
                        "Coarser tiled image heights must be aligned multiples of finer heights."
                    }
                }
                validateEdgeGrid(bounds.left, bounds.right, contentWidth(level))
                validateEdgeGrid(bounds.top, bounds.bottom, contentHeight(level))
                previous = level
            }
        }

        // Keep source getters, consumer callbacks and strict wire decoding outside the local presentation fallback.
        private fun canPresent(
            bounds: LongRect,
            levels: List<TiledImageLevel>,
            size: IntSize,
        ): Boolean =
            try {
                validateGeometry(bounds, levels, size)
                true
            } catch (_: IllegalArgumentException) {
                false
            } catch (_: ArithmeticException) {
                false
            }

        private fun contentWidth(level: TiledImageLevel): Long = level.tilePixelSize.width * level.contentUnitsPerPixel

        private fun contentHeight(level: TiledImageLevel): Long = level.tilePixelSize.height * level.contentUnitsPerPixel

        private fun validateEdgeGrid(
            minimum: Long,
            maximum: Long,
            tileExtent: Long,
        ) {
            val first = minimum.floorDiv(tileExtent)
            val last = (maximum - 1L).floorDiv(tileExtent)
            if (first < Long.MIN_VALUE / tileExtent || Long.MAX_VALUE / tileExtent <= last) {
                throw ArithmeticException("Tile grid exceeds Long coordinates.")
            }
        }
    }
}

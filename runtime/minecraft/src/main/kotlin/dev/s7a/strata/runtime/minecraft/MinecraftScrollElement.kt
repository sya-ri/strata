@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.DragScrollOptions
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.ScrollStateObserver
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.layout.LayoutScope
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.ClipChildrenNode
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.DragScrollNode
import dev.s7a.strata.node.LayoutNode
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.OverlayPaintNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.math.max
import kotlin.math.min
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Internal immutable description for a profile-backed Minecraft menu-list scroll viewport.
 *
 * The description owns one immutable content root plus the exact profile asset references required for background, separators, and scrollbar rendering.
 * Checked measure, layout, paint, and pointer failures escape into the retained tree's ordinary poisoning and cleanup contract.
 *
 * @param listBackground immutable 16 by 16 list texture.
 * @param headerSeparator immutable 32 by 2 header separator.
 * @param footerSeparator immutable 32 by 2 footer separator.
 * @param scrollRate positive logical wheel displacement multiplier.
 * @param content sole direct content root.
 * @param modifier active behavior applied to the viewport.
 * @param key optional stable identity among direct siblings.
 */
private class MinecraftScrollElement private constructor(
    @get:JvmSynthetic
    val listBackground: DrawImage,
    @get:JvmSynthetic
    val headerSeparator: DrawImage,
    @get:JvmSynthetic
    val footerSeparator: DrawImage,
    @get:JvmSynthetic
    val state: ScrollState,
    @get:JvmSynthetic
    val scrollRate: Int,
    content: Element,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        children = listOf(content),
        modifier = modifier,
    ) {
    /**
     * Retained one-child viewport implementing the verified Minecraft list geometry, clipping, paint order, and wheel/scrollbar interaction.
     */
    @Suppress("TooManyFunctions")
    private class Node(
        initialListBackground: DrawImage,
        initialHeaderSeparator: DrawImage,
        initialFooterSeparator: DrawImage,
        initialState: ScrollState,
        initialScrollRate: Int,
    ) : RetainedNode(),
        MeasureNode,
        LayoutNode,
        PaintNode,
        OverlayPaintNode,
        ClipChildrenNode,
        DragScrollNode,
        LifecycleNode {
        private val separatorSize = IntSize(32, 2)
        private var listBackground: DrawImage? = initialListBackground
        private var headerSeparator: DrawImage? = initialHeaderSeparator
        private var footerSeparator: DrawImage? = initialFooterSeparator
        private var state: ScrollState? = initialState
        private var stateObserver: ScrollStateObserver? = null
        private var scrollRate = initialScrollRate
        private var disposed = false

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            check(scope.childCount == 1) { "Minecraft Scroll requires exactly one retained child." }
            val child = scope.measureChild(0, Constraints(maxWidth = constraints.maxWidth))
            val contentHeight = child.height.coerceAtMost(Int.MAX_VALUE - 4) + 4
            val viewport =
                constraints.constrain(
                    IntSize(
                        if (constraints.maxWidth == Int.MAX_VALUE) child.width else constraints.maxWidth,
                        if (constraints.maxHeight == Int.MAX_VALUE) contentHeight else constraints.maxHeight,
                    ),
                )
            checkNotNull(state).updateGeometry(viewport.height, contentHeight, checkNotNull(stateObserver))
            return viewport
        }

        override fun layout(scope: LayoutScope) {
            check(scope.childCount == 1) { "Minecraft Scroll requires exactly one measured child." }
            val child = scope.measuredChildSize(0)
            val left = Math.subtractExact(scope.size.width, child.width) / 2
            val top = minOf(2, Int.MAX_VALUE - child.height) - checkNotNull(state).metricsFor(checkNotNull(stateObserver)).offset.toInt()
            scope.placeChild(0, IntOffset(left, top))
        }

        override fun paint(scope: PaintScope) {
            if (scope.size.width == 0 || scope.size.height == 0) return
            val phaseY = Math.addExact(scope.size.height, checkNotNull(state).metricsFor(checkNotNull(stateObserver)).offset.toInt())
            paintScaledTiles(
                scope,
                checkNotNull(listBackground),
                scope.size,
                phaseX = scope.size.width,
                phaseY = phaseY,
            )
        }

        override fun paintOverlay(scope: PaintScope) {
            if (scope.size.width == 0 || scope.size.height == 0) return
            paintHorizontalRepeat(scope, checkNotNull(headerSeparator), -separatorSize.height)
            if (scope.size.height <= Int.MAX_VALUE - separatorSize.height) {
                paintHorizontalRepeat(scope, checkNotNull(footerSeparator), scope.size.height)
            }
        }

        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult =
            when (event) {
                is PointerEvent.Scroll -> {
                    val delta = (event.deltaY * scrollRate).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE)
                    checkNotNull(state).scrollBy(delta, checkNotNull(stateObserver))
                    invalidate(DirtyMask.of(DirtyPhase.Layout, DirtyPhase.Paint))
                    InputResult.Consumed
                }

                is PointerEvent.Drag -> {
                    if (event.button === PointerButton.Primary && dragScrollOptions is DragScrollOptions.Enabled && checkNotNull(state).metricsFor(checkNotNull(stateObserver)).canScroll) {
                        scrollByDrag(-event.deltaY)
                        InputResult.Consumed
                    } else {
                        InputResult.Ignored
                    }
                }

                is PointerEvent.Press,
                is PointerEvent.Release,
                is PointerEvent.Move,
                -> {
                    InputResult.Ignored
                }
            }

        override val dragScrollOptions: DragScrollOptions
            get() = checkNotNull(state).dragScroll

        override val dragScrollIdentity: Any
            get() = checkNotNull(state)

        override val canDragScroll: Boolean
            get() = checkNotNull(state).metricsFor(checkNotNull(stateObserver)).canScroll

        override fun scrollByDrag(delta: Double): Double {
            val current = checkNotNull(state)
            val previous = current.metricsFor(checkNotNull(stateObserver)).offset
            current.scrollBy(delta, checkNotNull(stateObserver))
            invalidate(DirtyMask.of(DirtyPhase.Layout, DirtyPhase.Paint))
            return current.metricsFor(checkNotNull(stateObserver)).offset - previous
        }

        override fun attach() {
            stateObserver =
                checkNotNull(state).observeViewport {
                    if (acceptsObservedChanges.not()) return@observeViewport
                    invalidate(DirtyMask.of(DirtyPhase.Layout, DirtyPhase.Paint))
                }
        }

        override fun detach() = Unit

        override fun dispose() {
            if (disposed) return
            disposed = true
            stateObserver?.close()
            stateObserver = null
            state = null
            listBackground = null
            headerSeparator = null
            footerSeparator = null
        }

        /**
         * Updates the retained viewport from one reconciled immutable description.
         *
         * Equal values preserve cached output and scroll position, asset changes repaint, and replacing the state republishes geometry through measurement.
         * A rate-only change affects future input without geometry work.
         *
         * @param current next immutable description.
         * @return exact dirty phases required by the update.
         */
        @JvmSynthetic
        fun updateFrom(current: MinecraftScrollElement): DirtyMask {
            val stateChanged = state !== current.state
            val imagesChanged =
                listBackground != current.listBackground ||
                    headerSeparator != current.headerSeparator ||
                    footerSeparator != current.footerSeparator
            listBackground = current.listBackground
            headerSeparator = current.headerSeparator
            footerSeparator = current.footerSeparator
            if (stateChanged) {
                stateObserver?.close()
                state = current.state
                stateObserver =
                    current.state.observeViewport {
                        if (acceptsObservedChanges.not()) return@observeViewport
                        invalidate(DirtyMask.of(DirtyPhase.Layout, DirtyPhase.Paint))
                    }
            }
            scrollRate = current.scrollRate
            return when {
                stateChanged -> DirtyMask.of(DirtyPhase.Measure)
                imagesChanged -> DirtyMask.of(DirtyPhase.Paint)
                else -> DirtyMask.None
            }
        }

        private fun paintHorizontalRepeat(
            scope: PaintScope,
            image: DrawImage,
            top: Int,
        ) {
            if (fitsMinecraftTileBudget(scope.size.width, 1, separatorSize.width, 1).not()) {
                scope.blitImage(
                    image,
                    IntRect(0, 0, separatorSize.width, separatorSize.height),
                    IntRect(0, top, scope.size.width, top + separatorSize.height),
                )
                return
            }
            var left = 0
            while (left < scope.size.width) {
                val width = min(separatorSize.width, Math.subtractExact(scope.size.width, left))
                scope.blitImage(
                    image,
                    IntRect(0, 0, width, separatorSize.height),
                    IntRect(left, top, Math.addExact(left, width), Math.addExact(top, separatorSize.height)),
                )
                left = Math.addExact(left, width)
            }
        }

        private fun paintScaledTiles(
            scope: PaintScope,
            image: DrawImage,
            size: IntSize,
            phaseX: Int,
            phaseY: Int,
        ) {
            if (fitsMinecraftTileBudget(size.width, size.height, image.size.width * 2, image.size.height * 2, edgeSegments = 3).not()) {
                scope.blitImage(image, IntRect(0, 0, image.size.width, image.size.height), IntRect(0, 0, size.width, size.height))
                return
            }
            val horizontal = scaledAxisSegments(size.width, phaseX, image.size.width)
            val vertical = scaledAxisSegments(size.height, phaseY, image.size.height)
            for (y in vertical) {
                for (x in horizontal) {
                    scope.blitImage(
                        image,
                        IntRect(x.sourceStart, y.sourceStart, x.sourceEnd, y.sourceEnd),
                        IntRect(x.destinationStart, y.destinationStart, x.destinationEnd, y.destinationEnd),
                    )
                }
            }
        }

        private fun scaledAxisSegments(
            size: Int,
            phase: Int,
            sourceExtent: Int,
        ): List<AxisSegment> {
            val scale = 2
            val tileExtent = Math.multiplyExact(sourceExtent, scale)
            val output = ArrayList<AxisSegment>()
            var tileStart = -Math.floorMod(phase, tileExtent)
            while (tileStart < size) {
                val tileEnd = Math.addExact(tileStart, tileExtent)
                val start = max(0, tileStart)
                val end = min(size, tileEnd)
                var cursor = start
                var sourceOffset = Math.subtractExact(cursor, tileStart)
                val remainder = sourceOffset % scale
                if (remainder != 0 && cursor < end) {
                    val length = min(scale - remainder, Math.subtractExact(end, cursor))
                    val source = sourceOffset / scale
                    output += AxisSegment(source, source + 1, cursor, Math.addExact(cursor, length))
                    cursor = Math.addExact(cursor, length)
                    sourceOffset = Math.addExact(sourceOffset, length)
                }
                val completePixels = Math.subtractExact(end, cursor) / scale
                if (0 < completePixels) {
                    val source = sourceOffset / scale
                    val length = Math.multiplyExact(completePixels, scale)
                    output += AxisSegment(source, Math.addExact(source, completePixels), cursor, Math.addExact(cursor, length))
                    cursor = Math.addExact(cursor, length)
                    sourceOffset = Math.addExact(sourceOffset, length)
                }
                if (cursor < end) {
                    val source = sourceOffset / scale
                    output += AxisSegment(source, source + 1, cursor, end)
                }
                tileStart = tileEnd
            }
            return output
        }

        private data class AxisSegment(
            val sourceStart: Int,
            val sourceEnd: Int,
            val destinationStart: Int,
            val destinationEnd: Int,
        )
    }

    /**
     * Owns the private element type token and constructor-only factory.
     */
    companion object {
        private val TYPE: ElementType<MinecraftScrollElement, Node> =
            ElementType(
                elementClass = MinecraftScrollElement::class,
                nodeClass = Node::class,
                validateLocal = { element ->
                    require(element.listBackground.size == IntSize(16, 16)) { "Minecraft Scroll list background must be 16 by 16 pixels." }
                    require(element.headerSeparator.size == IntSize(32, 2)) { "Minecraft Scroll header separator must be 32 by 2 pixels." }
                    require(element.footerSeparator.size == IntSize(32, 2)) { "Minecraft Scroll footer separator must be 32 by 2 pixels." }
                    require(0 < element.scrollRate) { "Minecraft Scroll rate must be positive." }
                    require(element.children.size == 1) { "Minecraft Scroll requires exactly one content root." }
                },
                createNode = { element ->
                    Node(
                        element.listBackground,
                        element.headerSeparator,
                        element.footerSeparator,
                        element.state,
                        element.scrollRate,
                    )
                },
                updateNode = { _, current, node -> node.updateFrom(current) },
            )

        /**
         * Creates one private Scroll description without exposing its constructor to Java callers.
         *
         * @param listBackground immutable 16 by 16 list texture.
         * @param headerSeparator immutable 32 by 2 header separator.
         * @param footerSeparator immutable 32 by 2 footer separator.
         * @param scrollRate positive logical wheel displacement multiplier.
         * @param content sole content root.
         * @param modifier active component behavior.
         * @param key optional stable sibling identity.
         * @return one immutable Scroll description.
         */
        @JvmSynthetic
        fun create(
            listBackground: DrawImage,
            headerSeparator: DrawImage,
            footerSeparator: DrawImage,
            state: ScrollState,
            scrollRate: Int,
            content: Element,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element =
            MinecraftScrollElement(
                listBackground,
                headerSeparator,
                footerSeparator,
                state,
                scrollRate,
                content,
                modifier,
                key,
            )
    }
}

/**
 * Creates one internal Scroll description through the private retained implementation.
 *
 * @param listBackground immutable 16 by 16 list texture.
 * @param headerSeparator immutable 32 by 2 header separator.
 * @param footerSeparator immutable 32 by 2 footer separator.
 * @param scrollRate positive logical wheel displacement multiplier.
 * @param content sole content root.
 * @param modifier active component behavior.
 * @param key optional stable sibling identity.
 * @return one immutable Scroll description.
 */
@JvmSynthetic
internal fun createMinecraftScrollElement(
    listBackground: DrawImage,
    headerSeparator: DrawImage,
    footerSeparator: DrawImage,
    state: ScrollState,
    scrollRate: Int,
    content: Element,
    modifier: Modifier,
    key: ElementKey<*>?,
): Element =
    MinecraftScrollElement.create(
        listBackground,
        headerSeparator,
        footerSeparator,
        state,
        scrollRate,
        content,
        modifier,
        key,
    )

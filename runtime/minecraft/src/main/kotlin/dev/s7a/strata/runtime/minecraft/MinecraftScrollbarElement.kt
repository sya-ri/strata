@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.ScrollMetrics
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
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.PointerCaptureNode
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.math.max
import kotlin.math.min
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Internal independent Minecraft scrollbar linked to caller-owned scroll state.
 */
private class MinecraftScrollbarElement private constructor(
    val background: DrawImage,
    val thumb: DrawImage,
    val state: ScrollState,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        children = emptyList(),
        modifier = modifier,
    ) {
    @Suppress("TooManyFunctions") // One retained scrollbar owns drawing, captured input, geometry, and lifecycle callbacks.
    private class Node(
        initialBackground: DrawImage,
        initialThumb: DrawImage,
        initialState: ScrollState,
    ) : RetainedNode(),
        MeasureNode,
        PaintNode,
        PointerCaptureNode,
        LifecycleNode {
        private val spriteSize = IntSize(6, 32)
        private var background: DrawImage? = initialBackground
        private var thumb: DrawImage? = initialThumb
        private var state: ScrollState? = initialState
        private var observer: ScrollStateObserver? = null
        private var size = IntSize.Zero
        private var capturedGeometry: ScrollMetrics? = null
        private var grabOffset = 0.0
        private var disposed = false

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            check(scope.childCount == 0) { "Minecraft Scrollbar cannot have children." }
            val height = if (constraints.maxHeight == Int.MAX_VALUE) 40 else constraints.maxHeight
            val measured = constraints.constrain(IntSize(spriteSize.width, height))
            if (size != measured) capturedGeometry = null
            size = measured
            return measured
        }

        override fun paint(scope: PaintScope) {
            val metrics = checkNotNull(state).metrics
            if (metrics.canScroll.not() || scope.size.width == 0 || scope.size.height < 2) return
            paintVerticalNineSlice(scope, checkNotNull(background), 0, scope.size.height)
            val thumbHeight = thumbHeight(scope.size.height, metrics)
            paintVerticalNineSlice(scope, checkNotNull(thumb), thumbTop(scope.size.height, thumbHeight, metrics), thumbHeight)
        }

        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult =
            when (event) {
                is PointerEvent.Press -> {
                    if (event.button === PointerButton.Primary && 2 <= size.height && checkNotNull(state).metrics.canScroll) {
                        val metrics = checkNotNull(state).metrics
                        val height = thumbHeight(size.height, metrics)
                        val top = thumbTop(size.height, height, metrics)
                        if (localPosition.y in top until top + height) {
                            val exactTop = metrics.offset / metrics.maximumOffset * (size.height - height)
                            grabOffset = localPosition.y - exactTop
                        } else {
                            grabOffset = height / 2.0
                            scrollToPointer(localPosition)
                        }
                        InputResult.Consumed
                    } else {
                        InputResult.Ignored
                    }
                }

                is PointerEvent.Drag -> {
                    if (capturedGeometry != null && event.button === PointerButton.Primary) {
                        scrollToPointer(localPosition)
                        InputResult.Consumed
                    } else {
                        InputResult.Ignored
                    }
                }

                is PointerEvent.Release -> {
                    if (capturedGeometry != null && event.button === PointerButton.Primary) {
                        capturedGeometry = null
                        InputResult.Consumed
                    } else {
                        InputResult.Ignored
                    }
                }

                is PointerEvent.Move,
                is PointerEvent.Scroll,
                -> {
                    InputResult.Ignored
                }
            }

        override fun onPointerCaptureAcquired(button: PointerButton) {
            capturedGeometry = checkNotNull(state).metrics
        }

        override fun onPointerCaptureCancelled(button: PointerButton) {
            capturedGeometry = null
        }

        override fun attach() {
            observer =
                checkNotNull(state).observe { metrics ->
                    if (acceptsObservedChanges.not()) return@observe
                    val captured = capturedGeometry
                    if (captured != null && (metrics.viewportExtent != captured.viewportExtent || metrics.contentExtent != captured.contentExtent)) {
                        capturedGeometry = null
                    }
                    invalidate(DirtyMask.of(DirtyPhase.Paint))
                }
        }

        override fun detach() {
            capturedGeometry = null
        }

        override fun dispose() {
            if (disposed) return
            disposed = true
            capturedGeometry = null
            observer?.close()
            observer = null
            state = null
            background = null
            thumb = null
        }

        fun updateFrom(current: MinecraftScrollbarElement): DirtyMask {
            val imagesChanged = background != current.background || thumb != current.thumb
            val stateChanged = state !== current.state
            if (stateChanged) {
                capturedGeometry = null
                observer?.close()
                state = current.state
                attach()
            }
            background = current.background
            thumb = current.thumb
            return if (imagesChanged || stateChanged) DirtyMask.of(DirtyPhase.Paint) else DirtyMask.None
        }

        private fun scrollToPointer(localPosition: IntOffset) {
            val currentState = checkNotNull(state)
            val currentObserver = checkNotNull(observer)
            val metrics = currentState.metrics
            if (metrics.canScroll.not()) return
            val travel = Math.subtractExact(size.height, thumbHeight(size.height, metrics))
            val fraction = ((localPosition.y - grabOffset) / travel).coerceIn(0.0, 1.0)
            currentState.scrollTo(metrics.maximumOffset * fraction, currentObserver)
            invalidate(DirtyMask.of(DirtyPhase.Paint))
        }

        private fun thumbHeight(
            height: Int,
            metrics: ScrollMetrics,
        ): Int {
            val natural = (height.toLong() * metrics.viewportExtent / metrics.contentExtent).toInt()
            val travel = minOf(8, maxOf(1, height / 5))
            val maximum = height - travel
            return natural.coerceIn(minOf(spriteSize.height, maximum), maximum)
        }

        private fun thumbTop(
            height: Int,
            thumbHeight: Int,
            metrics: ScrollMetrics,
        ): Int {
            val travel = Math.subtractExact(height, thumbHeight)
            val fraction = metrics.offset / metrics.maximumOffset
            return max(0, (fraction * travel.toDouble()).toInt())
        }

        private fun paintVerticalNineSlice(
            scope: PaintScope,
            image: DrawImage,
            top: Int,
            height: Int,
        ) {
            if (height == 0) return
            val width = minOf(scope.size.width, spriteSize.width)
            if (height == spriteSize.height || fitsMinecraftTileBudget(1, height, 1, spriteSize.height - 2).not()) {
                scope.blitImage(image, IntRect(0, 0, spriteSize.width, spriteSize.height), IntRect(0, top, width, top + height))
                return
            }
            val border = min(1, height / 2)
            if (0 < border) {
                scope.blitImage(image, IntRect(0, 0, spriteSize.width, border), IntRect(0, top, width, top + border))
            }
            var destinationTop = top + border
            val centerBottom = top + height - border
            while (destinationTop < centerBottom) {
                val chunk = min(spriteSize.height - border * 2, centerBottom - destinationTop)
                scope.blitImage(
                    image,
                    IntRect(0, border, spriteSize.width, border + chunk),
                    IntRect(0, destinationTop, width, destinationTop + chunk),
                )
                destinationTop += chunk
            }
            if (0 < border) {
                val bottom = top + height
                scope.blitImage(
                    image,
                    IntRect(0, spriteSize.height - border, spriteSize.width, spriteSize.height),
                    IntRect(0, bottom - border, width, bottom),
                )
            }
        }
    }

    companion object {
        private val TYPE: ElementType<MinecraftScrollbarElement, Node> =
            ElementType(
                elementClass = MinecraftScrollbarElement::class,
                nodeClass = Node::class,
                validateLocal = { element ->
                    require(element.background.size == IntSize(6, 32)) { "Minecraft Scrollbar background must be 6 by 32 pixels." }
                    require(element.thumb.size == IntSize(6, 32)) { "Minecraft Scrollbar thumb must be 6 by 32 pixels." }
                    require(element.children.isEmpty()) { "Minecraft Scrollbar cannot have children." }
                },
                createNode = { element -> Node(element.background, element.thumb, element.state) },
                updateNode = { _, current, node -> node.updateFrom(current) },
            )

        fun create(
            background: DrawImage,
            thumb: DrawImage,
            state: ScrollState,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = MinecraftScrollbarElement(background, thumb, state, modifier, key)
    }
}

/**
 * Creates one independent profile-backed scrollbar description.
 */
internal fun createMinecraftScrollbarElement(
    background: DrawImage,
    thumb: DrawImage,
    state: ScrollState,
    modifier: Modifier,
    key: ElementKey<*>?,
): Element = MinecraftScrollbarElement.create(background, thumb, state, modifier, key)

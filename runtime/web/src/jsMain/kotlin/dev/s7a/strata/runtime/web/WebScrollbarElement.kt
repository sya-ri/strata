@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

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
import dev.s7a.strata.input.PointerGesture
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.PointerCaptureNode
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Independently placed scrollbar borrowing the same state as a viewport or native multiline editor.
 */
internal class WebScrollbarElement(
    val state: ScrollState,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional, TYPE, modifier = modifier) {
    /**
     * Owns one metrics observation and an optional captured thumb gesture.
     */
    private class Node(
        initial: WebScrollbarElement,
    ) : RetainedNode(),
        MeasureNode,
        PaintNode,
        PointerCaptureNode,
        LifecycleNode {
        private var state: ScrollState? = initial.state
        private var observer: ScrollStateObserver? = null
        private var track = IntSize.Zero
        private val height: Int get() = track.height
        private var grabOffset = 0.0
        private var captured: ScrollMetrics? = null

        override fun onPointerGesture(
            gesture: PointerGesture,
            localPosition: IntOffset,
        ): InputResult {
            if (gesture !is PointerGesture.Pan || height <= thumbHeight) return InputResult.Ignored
            val metrics = checkNotNull(state).metrics
            checkNotNull(state).scrollBy((gesture.deltaY * metrics.maximumOffset / (height - thumbHeight)).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE), checkNotNull(observer))
            invalidate(DirtyMask.of(DirtyPhase.Paint))
            return InputResult.Consumed
        }

        private val thumbHeight: Int get() {
            val metrics = checkNotNull(state).metrics
            if (metrics.canScroll.not() || height < 2) return height
            val natural = (height.toLong() * metrics.viewportExtent / metrics.contentExtent).toInt()
            return maxOf(12, natural).coerceAtMost(height - 1)
        }

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            val preferred = if (constraints.maxHeight == Int.MAX_VALUE) 40 else constraints.maxHeight
            val size = constraints.constrain(IntSize(6, preferred))
            if (track != size) captured = null
            track = size
            return size
        }

        override fun paint(scope: PaintScope) {
            if (scope.size.width == 0 || height == 0) return
            scope.fillRectangle(IntRect(0, 0, scope.size.width, height), ArgbColor(0xff333333.toInt()))
            val top = thumbTop.toInt()
            scope.fillRectangle(IntRect(0, top, scope.size.width, top + thumbHeight), ArgbColor(0xffaaaaaa.toInt()))
        }

        private val thumbTop: Double get() {
            val metrics = checkNotNull(state).metrics
            return if (metrics.canScroll) metrics.offset / metrics.maximumOffset * (height - thumbHeight) else 0.0
        }

        private fun positionThumb(
            y: Int,
            beginDrag: Boolean,
        ): InputResult {
            if (height <= thumbHeight) return InputResult.Ignored
            if (beginDrag) {
                val top = thumbTop
                if (y in top.toInt() until top.toInt() + thumbHeight) {
                    grabOffset = y - top
                    return InputResult.Consumed
                }
                grabOffset = thumbHeight / 2.0
            }
            val current = checkNotNull(state)
            val fraction = ((y - grabOffset) / (height - thumbHeight)).coerceIn(0.0, 1.0)
            current.scrollTo(current.metrics.maximumOffset * fraction, checkNotNull(observer))
            invalidate(DirtyMask.of(DirtyPhase.Paint))
            return InputResult.Consumed
        }

        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult =
            when (event) {
                is PointerEvent.Press -> {
                    if (event.button == PointerButton.Primary) positionThumb(localPosition.y, beginDrag = true) else InputResult.Ignored
                }

                is PointerEvent.Drag -> {
                    if (captured != null && event.button == PointerButton.Primary) {
                        positionThumb(localPosition.y, beginDrag = false)
                    } else {
                        InputResult.Ignored
                    }
                }

                is PointerEvent.Scroll -> {
                    val current = checkNotNull(state)
                    if (current.metrics.canScroll && event.deltaY != 0.0) {
                        current.scrollBy((event.deltaY * 9).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE), checkNotNull(observer))
                        invalidate(DirtyMask.of(DirtyPhase.Paint))
                        InputResult.Consumed
                    } else {
                        InputResult.Ignored
                    }
                }

                is PointerEvent.Release -> {
                    if (captured != null && event.button == PointerButton.Primary) {
                        captured = null
                        InputResult.Consumed
                    } else {
                        InputResult.Ignored
                    }
                }

                is PointerEvent.Move -> {
                    InputResult.Ignored
                }
            }

        override fun onPointerCaptureAcquired(button: PointerButton) {
            captured = checkNotNull(state).metrics
        }

        override fun onPointerCaptureCancelled(button: PointerButton) {
            captured = null
        }

        override fun attach() {
            observer =
                checkNotNull(state).observe { metrics ->
                    if (acceptsObservedChanges.not()) return@observe
                    val active = captured
                    if (active != null && (metrics.viewportExtent != active.viewportExtent || metrics.contentExtent != active.contentExtent)) {
                        captured = null
                    }
                    invalidate(DirtyMask.of(DirtyPhase.Paint))
                }
        }

        override fun detach() {
            observer?.close()
            observer = null
            captured = null
        }

        override fun dispose() {
            state = null
        }

        /**
         * Replaces an explicitly changed navigation owner and releases its old observation.
         */
        fun update(current: WebScrollbarElement): DirtyMask {
            if (state === current.state) return DirtyMask.None
            detach()
            state = current.state
            attach()
            return DirtyMask.of(DirtyPhase.Paint)
        }
    }

    private companion object {
        val TYPE = ElementType(WebScrollbarElement::class, Node::class, { _ -> }, ::Node, { _, current, node -> node.update(current) })
    }
}

package dev.s7a.strata.runtime

import dev.s7a.strata.component.DragScrollOptions
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerGesture
import dev.s7a.strata.node.ClipChildrenNode
import dev.s7a.strata.node.DragScrollNode
import dev.s7a.strata.node.HorizontalDragNode
import dev.s7a.strata.node.PointerCaptureNode
import dev.s7a.strata.node.PointerHoverNode
import dev.s7a.strata.node.PointerInputNode
import kotlin.math.abs

/**
 * Dispatches pointer events through laid-out retained nodes and owns one captured gesture.
 *
 * The enclosing tree serializes every operation on its owner thread.
 * One capture holds its owner and button, plus a pending hit or drag recognizer for touch scrolling.
 * One released fling retains only its viewport and bounded motion until interruption, completion, or cleanup.
 * Callback failures propagate unchanged after the capture reference has been cleared when appropriate.
 */
@Suppress("TooManyFunctions") // Pointer capture, gesture hit testing and cleanup share one retained input owner.
internal class InputPipeline(
    private val focusedInputPipeline: FocusedInputPipeline,
    private val synchronizeGeometry: (RetainedNode) -> Unit,
) {
    /**
     * True only while the previous capture owner receives its synchronous cancellation event.
     */
    var cancellingCapture: Boolean = false
        private set

    private var capture: Capture? = null
    private var cancelledScroll = false
    private var momentum: Momentum? = null
    private var frameTime: FrameTime? = null
    private var frameSeconds = 0.0

    /**
     * Advances kinetic input before the owning session applies its next frame cutoff.
     */
    fun advanceScroll(
        root: RetainedNode?,
        time: FrameTime,
    ) {
        val previous = frameTime
        frameTime = time
        frameSeconds = if (previous != null) secondsBetween(previous.nanoseconds, time.nanoseconds).coerceAtLeast(0.0) else 0.0
        val current = momentum ?: return
        if (root == null) {
            momentum = null
            return
        }
        synchronizeGeometry(root)
        val input = current.owner.node as DragScrollNode
        val invalidOwner = containsPlaced(root.effectiveRoot, current.owner).not() || scrollInterrupted(current.owner, current.identity)
        if (invalidOwner) {
            stopMomentum()
            return
        }
        val options = input.dragScrollOptions as? DragScrollOptions.Enabled
        val inactive = input.canDragScroll.not() || options?.inertia !is DragScrollOptions.Inertia.Enabled
        if (inactive) {
            momentum = null
            return
        }
        val delta = current.motion.advance(time.nanoseconds)
        val consumed = if (delta != 0.0) input.scrollByDrag(delta) else 0.0
        check(consumed.isFinite()) { "Drag scrolling must return a finite consumed displacement." }
        if (current.motion.active.not() || SCROLL_EPSILON < abs(consumed - delta)) momentum = null
    }

    /**
     * Stops kinetic navigation when another navigation input takes over.
     */
    fun stopMomentum() {
        momentum = null
    }

    /**
     * Hit-tests one recognized navigation gesture without pointer activation or focus acquisition.
     */
    fun dispatchGesture(
        root: RetainedNode,
        gesture: PointerGesture,
    ): InputResult {
        stopMomentum()
        return dispatchGestureNode(root.effectiveRoot, gesture, ancestorAllowsHit = true)
    }

    private fun dispatchGestureNode(
        retained: RetainedEntry,
        gesture: PointerGesture,
        ancestorAllowsHit: Boolean,
    ): InputResult {
        val descendantsAllowHit = ancestorAllowsHit && ((retained.node is ClipChildrenNode).not() || retained.containsBounds(gesture.position))
        if (descendantsAllowHit) {
            for (index in (0 until retained.effectiveChildCount).reversed()) {
                val child = retained.effectiveChildAt(index)
                if (child.placed) {
                    val result = dispatchGestureNode(child, gesture, ancestorAllowsHit = true)
                    if (result == InputResult.Consumed) return result
                }
            }
        }
        val input = retained.node as? PointerInputNode ?: return InputResult.Ignored
        if (ancestorAllowsHit.not() || retained.hitsPointer(gesture.position).not()) return InputResult.Ignored
        val localGesture =
            when (gesture) {
                is PointerGesture.Pan -> gesture.copy(deltaX = retained.localToTree.localDelta(gesture.deltaX), deltaY = retained.localToTree.localDelta(gesture.deltaY))
                is PointerGesture.Zoom -> gesture
            }
        return input.onPointerGesture(localGesture, retained.localToTree.localPosition(gesture.position))
    }

    /**
     * Dispatches [event] deepest and topmost first.
     *
     * @param root the laid-out retained root.
     * @param event the tree-coordinate event.
     * @return consumed when a node handles the event, otherwise ignored.
     */
    fun dispatch(
        root: RetainedNode,
        event: PointerEvent,
    ): InputResult {
        when (event) {
            is PointerEvent.Move,
            is PointerEvent.Drag,
            -> visitHover(root.effectiveRoot, event.position)

            is PointerEvent.Press,
            is PointerEvent.Release,
            is PointerEvent.Scroll,
            -> Unit
        }
        if (consumeCancelledScroll(event)) return InputResult.Consumed
        val stopped = momentum
        if (event is PointerEvent.Press || event is PointerEvent.Scroll) stopMomentum()
        val captured = capture
        if (captured != null && captured.accepts(event)) {
            if (captured.scroll != null) return dispatchScroll(root, captured, event)
            if (event is PointerEvent.Release) capture = null
            val input = captured.owner.node as PointerCaptureNode
            input.onPointerEvent(eventFor(captured.owner, event), localPosition(captured.owner, event))
            return InputResult.Consumed
        }
        if (capture == null && event is PointerEvent.Press && event.button === PointerButton.Primary) {
            if (beginScroll(root, event, stopped?.owner)) return InputResult.Consumed
        }
        return dispatchDirect(root, event)
    }

    // Late drags would otherwise hit-test as a new input on the replacement viewport.
    private fun consumeCancelledScroll(event: PointerEvent): Boolean {
        if (cancelledScroll.not()) return false
        val button =
            when (event) {
                is PointerEvent.Press -> event.button
                is PointerEvent.Drag -> event.button
                is PointerEvent.Release -> event.button
                else -> return false
            }
        if (button !== PointerButton.Primary) return false
        cancelledScroll = event is PointerEvent.Drag
        return event !is PointerEvent.Press
    }

    private fun beginScroll(
        root: RetainedNode,
        press: PointerEvent.Press,
        stopped: RetainedEntry?,
    ): Boolean {
        val hit = inputHit(root.effectiveRoot, press.position, true) ?: return false
        val viewport = scrollAncestor(hit, press.position) ?: return false
        val input = viewport.node as DragScrollNode
        val options = checkNotNull(input.dragScrollOptions as? DragScrollOptions.Enabled)
        capture = Capture(viewport, press.button, ScrollGesture(input.dragScrollIdentity, options, press, hit, frameTime?.nanoseconds, stopped !== viewport))
        return true
    }

    private fun dispatchDirect(
        root: RetainedNode,
        event: PointerEvent,
    ): InputResult {
        if (event is PointerEvent.Press && event.button === PointerButton.Primary) {
            focusedInputPipeline.acquireFromPointer(root, event.position)
        }
        return dispatchNode(root.effectiveRoot, event, ancestorAllowsHit = true)
    }

    private fun dispatchScroll(
        root: RetainedNode,
        captured: Capture,
        event: PointerEvent,
    ): InputResult {
        val gesture = checkNotNull(captured.scroll)
        val scale = captured.owner.localToTree.scale
        val input = captured.owner.node as DragScrollNode
        if (event is PointerEvent.Release) {
            releaseScroll(root, captured, event)
        } else {
            when (val drag = gesture.drag(event.position, scale, frameTime?.nanoseconds)) {
                is ScrollGesture.Drag.Scroll -> {
                    input.scrollByDrag(drag.delta)
                }

                is ScrollGesture.Drag.Horizontal -> {
                    if (inputHit(root.effectiveRoot, drag.press.position, true) === drag.hit) {
                        capture = null
                        dispatchDirect(root, drag.press)
                        synchronizeGeometry(root)
                        dispatch(
                            root,
                            PointerEvent.Drag(
                                event.position,
                                captured.button,
                                event.position.x.toDouble() - drag.press.position.x,
                                event.position.y.toDouble() - drag.press.position.y,
                            ),
                        )
                    } else {
                        cancelCapture()
                    }
                }

                null -> {}
            }
        }
        return InputResult.Consumed
    }

    private fun releaseScroll(
        root: RetainedNode,
        captured: Capture,
        event: PointerEvent.Release,
    ) {
        capture = null
        val gesture = checkNotNull(captured.scroll)
        val input = captured.owner.node as DragScrollNode
        when (val release = gesture.release(event.position, captured.owner.localToTree.scale, frameTime?.nanoseconds, frameSeconds)) {
            is ScrollGesture.Release.Tap -> {
                // The press is replayed at its original coordinates, which may now belong to another row.
                val start = release.press.position
                val sameStart = start == event.position || inputHit(root.effectiveRoot, start, true) === release.hit
                if (sameStart && captured.owner.hitsPointer(event.position) && inputHit(root.effectiveRoot, event.position, true) === release.hit) {
                    dispatchDirect(root, release.press)
                    synchronizeGeometry(root)
                    dispatch(root, event)
                }
            }

            is ScrollGesture.Release.Momentum -> {
                val time = frameTime?.nanoseconds
                val inertia = (input.dragScrollOptions as? DragScrollOptions.Enabled)?.inertia
                if (time != null && input.canDragScroll && inertia is DragScrollOptions.Inertia.Enabled) {
                    val motion = ScrollMomentum(release.velocity, time, inertia.deceleration)
                    if (motion.active) momentum = Momentum(captured.owner, input.dragScrollIdentity, motion)
                }
            }

            ScrollGesture.Release.Cancelled -> {}
        }
    }

    private fun inputHit(
        retained: RetainedEntry,
        position: IntOffset,
        ancestorAllowsHit: Boolean,
    ): RetainedEntry? {
        val descendantsAllowHit = ancestorAllowsHit && ((retained.node is ClipChildrenNode).not() || retained.containsBounds(position))
        if (descendantsAllowHit) {
            for (index in (0 until retained.effectiveChildCount).reversed()) {
                val child = retained.effectiveChildAt(index)
                if (child.placed) inputHit(child, position, true)?.let { return it }
            }
        }
        return retained.takeIf { ancestorAllowsHit && it.node is PointerInputNode && it.hitsPointer(position) }
    }

    private fun scrollAncestor(
        hit: RetainedEntry,
        position: IntOffset,
    ): RetainedEntry? {
        if (hit.node is PointerCaptureNode && hit.node !is HorizontalDragNode) return null
        var entry: RetainedEntry? = hit
        var fallback: RetainedEntry? = null
        while (entry != null) {
            val input = entry.node as? DragScrollNode
            if (input != null && input.dragScrollOptions is DragScrollOptions.Enabled && entry.hitsPointer(position)) {
                if (fallback == null) fallback = entry
                if (input.canDragScroll) return entry
            }
            entry = entry.parent
        }
        return fallback
    }

    /**
     * Cancels capture when its owner no longer participates in committed layout.
     *
     * @param root current logical root after all placement has completed on the tree owner thread.
     * @throws Throwable when the cancelled owner rejects its notification; capture is already cleared.
     */
    fun layoutCommitted(root: RetainedNode) {
        val captured = capture
        if (captured != null && (containsPlaced(root.effectiveRoot, captured.owner).not() || scrollInterrupted(captured.owner, captured.scroll?.identity))) cancelCapture()
        val moving = momentum
        if (moving != null && (containsPlaced(root.effectiveRoot, moving.owner).not() || scrollInterrupted(moving.owner, moving.identity))) stopMomentum()
    }

    private fun scrollInterrupted(
        owner: RetainedEntry,
        identity: Any?,
    ): Boolean =
        identity != null &&
            (owner.measuredSize.width == 0 || owner.measuredSize.height == 0 || (owner.node as DragScrollNode).dragScrollIdentity !== identity)

    /**
     * Cancels capture before one retained component or modifier starts its lifecycle cleanup.
     *
     * @param entry owner-thread entry whose callbacks and resources have not yet been disposed.
     * @throws Throwable when cancellation fails; the caller must continue remaining lifecycle cleanup.
     */
    fun entryWillCleanup(entry: RetainedEntry) {
        val captured = capture
        if (captured?.owner === entry || captured?.scroll?.references(entry) == true) cancelCapture()
        if (momentum?.owner === entry) stopMomentum()
    }

    /**
     * Clears the retained capture reference before notifying its previous owner once.
     *
     * This owner-thread operation is a no-op without capture and does not dispose or otherwise retain the node.
     *
     * @throws Throwable when the captured owner's cancellation callback fails.
     */
    fun cancelCapture() {
        stopMomentum()
        val captured = capture ?: return
        capture = null
        if (captured.scroll != null) {
            cancelledScroll = true
            return
        }
        cancellingCapture = true
        try {
            (captured.owner.node as PointerCaptureNode).onPointerCaptureCancelled(captured.button)
        } finally {
            cancellingCapture = false
        }
    }

    /**
     * Clears hover before a retained session detaches or resets input, attempting every retained observer.
     *
     * Previously entered observers may now be unplaced, so this reset traverses them without changing ordinary hit testing.
     *
     * @param root the installed retained root whose hover state is being reset.
     * @throws Throwable when a hover callback rejects the exit transition.
     */
    fun clearHover(root: RetainedNode) {
        val failures = FailureAccumulator()
        visitHover(root.effectiveRoot, position = null, failures = failures)
        failures.throwIfPresent()
    }

    private fun visitHover(
        retained: RetainedEntry,
        position: IntOffset?,
        failures: FailureAccumulator? = null,
    ) {
        val childPosition = position?.takeIf { retained.node !is ClipChildrenNode || retained.containsBounds(it) }
        for (index in (0 until retained.effectiveChildCount).reversed()) {
            val child = retained.effectiveChildAt(index)
            if (child.placed || failures != null) visitHover(child, childPosition, failures)
        }
        val hover = retained.node as? PointerHoverNode ?: return
        if (failures != null) {
            failures.capture { hover.onPointerHover(false) }
        } else if (retained.placed) {
            hover.onPointerHover(position != null && retained.hitsPointer(position))
        }
    }

    private fun dispatchNode(
        retained: RetainedEntry,
        event: PointerEvent,
        ancestorAllowsHit: Boolean,
    ): InputResult {
        val descendantsAllowHit =
            ancestorAllowsHit &&
                ((retained.node is ClipChildrenNode).not() || retained.containsBounds(event.position))
        if (descendantsAllowHit) {
            for (index in (0 until retained.effectiveChildCount).reversed()) {
                val child = retained.effectiveChildAt(index)
                if (child.placed) {
                    val result = dispatchNode(child, event, ancestorAllowsHit = true)
                    if (result === InputResult.Consumed) {
                        return result
                    }
                }
            }
        }
        val input = retained.node as? PointerInputNode
        if (input != null && ancestorAllowsHit && retained.hitsPointer(event.position)) {
            val result = input.onPointerEvent(eventFor(retained, event), localPosition(retained, event))
            if (result === InputResult.Consumed && event is PointerEvent.Press) {
                if (capture == null && input is PointerCaptureNode) {
                    capture = Capture(retained, event.button)
                    input.onPointerCaptureAcquired(event.button)
                }
            }
            return result
        }
        return InputResult.Ignored
    }

    private fun localPosition(
        retained: RetainedEntry,
        event: PointerEvent,
    ): IntOffset = retained.localToTree.localPosition(event.position)

    private fun containsPlaced(
        retained: RetainedEntry,
        owner: RetainedEntry,
    ): Boolean {
        if (retained.placed.not()) return false
        if (retained === owner) return true
        for (index in 0 until retained.effectiveChildCount) {
            if (containsPlaced(retained.effectiveChildAt(index), owner)) return true
        }
        return false
    }

    private data class Capture(
        val owner: RetainedEntry,
        val button: PointerButton,
        val scroll: ScrollGesture? = null,
    ) {
        fun accepts(event: PointerEvent): Boolean =
            when (event) {
                is PointerEvent.Move -> true
                is PointerEvent.Drag -> event.button == button
                is PointerEvent.Release -> event.button == button
                is PointerEvent.Press, is PointerEvent.Scroll -> false
            }
    }

    private data class Momentum(
        val owner: RetainedEntry,
        val identity: Any,
        val motion: ScrollMomentum,
    )

    private companion object {
        /**
         * Logical-pixel tolerance for floating-point displacement at a scroll boundary.
         */
        const val SCROLL_EPSILON = 0.000001
    }
}

private fun TreeTransform.localDelta(delta: Double): Double = (delta / scale).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE)

private fun eventFor(
    retained: RetainedEntry,
    event: PointerEvent,
): PointerEvent {
    if (event !is PointerEvent.Drag || retained.localToTree.scale == 1.0) return event
    return PointerEvent.Drag(
        position = event.position,
        button = event.button,
        deltaX = retained.localToTree.localDelta(event.deltaX),
        deltaY = retained.localToTree.localDelta(event.deltaY),
    )
}

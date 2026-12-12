@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.layout

import dev.s7a.strata.action.ActionDispatcher
import dev.s7a.strata.action.ComponentActions
import dev.s7a.strata.action.ListLoadRequest
import dev.s7a.strata.component.DragScrollOptions
import dev.s7a.strata.component.ScrollStateObserver
import dev.s7a.strata.component.VirtualListController
import dev.s7a.strata.component.VirtualListJump
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerGesture
import dev.s7a.strata.internal.toIntExact
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.ClipChildrenNode
import dev.s7a.strata.node.ConstrainedChildrenNode
import dev.s7a.strata.node.DeclarationProjectionNode
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.DragScrollNode
import dev.s7a.strata.node.LayoutNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.SessionAttachmentNode
import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.projection.DeclarationProjection
import dev.s7a.strata.projection.ProjectionAction
import dev.s7a.strata.projection.ProjectionDragScrollOptions
import dev.s7a.strata.projection.ProjectionScrollBinding
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.StateObservation
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Internal fixed-row viewport that materializes only its visible keyed item descriptions.
 *
 * Data access and deferred content construction occur on the retained tree owner thread immediately before measurement.
 * The indexed source may represent a known finite range without allocating an intermediate item list and may be explicitly refreshed after caller-owned mutation.
 */
internal class VirtualListElement(
    internal val state: VirtualListState<Any>,
    internal val initialItemCount: Int,
    internal val itemCount: () -> Int,
    internal val itemAt: (Int) -> Any,
    internal val keyAt: (Int) -> Any,
    internal val indexOfKey: (Any, Int) -> Int?,
    internal val itemContent: (Any) -> Element,
    internal val viewportSize: IntSize?,
    internal val rowHeight: Int,
    internal val scrollRate: Int,
    internal val canLoadLeading: Boolean,
    internal val canLoadTrailing: Boolean,
    internal val actions: ActionDispatcher,
    key: ElementKey<*>?,
    modifier: Modifier,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        children = emptyList(),
        modifier = modifier,
    ) {
    /**
     * Retained viewport owner that reconciles visible rows and synchronizes navigation geometry.
     */
    @Suppress("TooManyFunctions") // Virtualization, input, layout, navigation, and lifecycle meet at one retained viewport owner.
    internal class Node(
        initial: VirtualListElement,
    ) : RetainedNode(),
        ConstrainedChildrenNode,
        MeasureNode,
        LayoutNode,
        DragScrollNode,
        ClipChildrenNode,
        SessionAttachmentNode,
        DeclarationProjectionNode,
        VirtualListController<Any> {
        private var state = initial.state
        private var itemCount = initial.initialItemCount
        private var itemCountProvider = initial.itemCount
        private var itemAt = initial.itemAt
        private var keyAt = initial.keyAt
        private var indexOfKey = initial.indexOfKey
        private var itemContent = initial.itemContent
        private var requestedViewportSize = initial.viewportSize
        private var viewportSize = initial.viewportSize ?: IntSize.Zero
        private var rowHeight = initial.rowHeight
        private var scrollRate = initial.scrollRate
        private var canLoadLeading = initial.canLoadLeading
        private var canLoadTrailing = initial.canLoadTrailing
        private var actions = initial.actions
        private var visibleStart = 0
        private var cachedStart = 0
        private var cachedEndExclusive = 0
        private var cachedChildren: List<Element> = emptyList()
        private var cachedRows: List<CachedRow> = emptyList()
        private var anchorKey: Any? = null
        private var anchorIntraRowOffset = 0.0
        private var observer: ScrollStateObserver? = null
        private var attached = false

        override fun prepareDeclaration() {
            require(requestedViewportSize != null) { "Automatic VirtualList sizing requires local layout; remote declarations must specify viewportSize." }
            state.scrollState.updateGeometry(viewportSize.height, (itemCount.toLong() * rowHeight).toIntExact(), checkNotNull(observer))
        }

        override val declarationProjection: DeclarationProjection<*>
            get() =
                DeclarationProjection(BuiltinProjection.VirtualList.type, this) { node, scope ->
                    ProjectionValue.Sequence(
                        listOf(
                            ProjectionValue.Integer(node.viewportSize.width.toLong()),
                            ProjectionValue.Integer(node.viewportSize.height.toLong()),
                            ProjectionValue.Integer(node.rowHeight.toLong()),
                            ProjectionValue.Integer(node.scrollRate.toLong()),
                            ProjectionValue.Integer(node.itemCount.toLong()),
                            ProjectionValue.Integer(node.visibleStart.toLong()),
                            ProjectionScrollBinding.project(scope, node.state.scrollState),
                            ProjectionValue.Integer(
                                scope.action(
                                    ProjectionAction(BuiltinProjection.VirtualList.type, { value ->
                                        requireNotNull(value as? ProjectionValue.Real).value.also { require(it in -Int.MAX_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) }
                                    }) { delta -> node.requestBoundaryItems(delta) },
                                ),
                            ),
                            ProjectionDragScrollOptions.encode(node.state.scrollState.dragScroll),
                        ),
                    )
                }

        override fun dynamicChildren(constraints: Constraints): List<Element> {
            val requested = requestedViewportSize
            viewportSize =
                if (requested != null) {
                    require(constraints.isSatisfiedBy(requested)) { "VirtualList constraints must contain its requested viewport size." }
                    requested
                } else {
                    require(constraints.maxWidth != Int.MAX_VALUE && constraints.maxHeight != Int.MAX_VALUE) {
                        "Automatic VirtualList sizing requires bounded width and height; use weight, fillMaxSize, size or viewportSize."
                    }
                    IntSize(constraints.maxWidth, constraints.maxHeight)
                }
            state.scrollState.updateGeometry(viewportSize.height, (itemCount.toLong() * rowHeight).toIntExact(), checkNotNull(observer))
            return dynamicChildren()
        }

        override fun dynamicChildren(): List<Element> {
            if (itemCount == 0 || viewportSize.width == 0 || viewportSize.height == 0) {
                clearCachedChildren()
                if (itemCount == 0) clearAnchor()
                return emptyList()
            }
            val offset = state.scrollState.metricsFor(checkNotNull(observer)).offset
            val first = (offset / rowHeight.toDouble()).toInt().coerceIn(0, itemCount - 1)
            rememberAnchor(first, offset)
            val lastVisible = ((offset + viewportSize.height - 1.0) / rowHeight.toDouble()).toInt().coerceIn(first, itemCount - 1)
            visibleStart = maxOf(0, first - OVERSCAN_ROWS)
            val endExclusive = minOf(itemCount.toLong(), lastVisible.toLong() + OVERSCAN_ROWS + 1L).toInt()
            if (cachedChildren.isNotEmpty() && cachedStart == visibleStart && cachedEndExclusive == endExclusive) {
                return cachedChildren
            }
            var completed = false
            val rows =
                try {
                    (visibleStart until endExclusive).map(::rowAt).also { completed = true }
                } finally {
                    if (completed.not()) clearCachedChildren()
                }
            cachedStart = visibleStart
            cachedEndExclusive = endExclusive
            cachedRows = rows
            cachedChildren = rows.map { it.element }
            return cachedChildren
        }

        private fun rowAt(index: Int): CachedRow {
            val item = itemAt(index)
            val itemKey = keyAt(index)
            val previous = cachedRows.getOrNull(index - cachedStart)?.takeIf { it.reusable && it.item === item }
            if (previous != null && StateObservation.compare { previous.key == itemKey }) {
                return previous
            }
            val (child, readsState) = StateObservation.captureReads { itemContent(item) }
            return CachedRow(
                item = item,
                key = itemKey,
                element =
                    StackElement(
                        contentAlignment = Alignment.TopStart,
                        key = ElementKey(itemKey),
                        children = listOf(child),
                        modifier = Modifier,
                    ),
                reusable = readsState.not(),
            )
        }

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            require(constraints.isSatisfiedBy(viewportSize)) { "VirtualList constraints must contain its requested viewport size." }
            for (index in 0 until scope.childCount) {
                scope.measureChild(index, Constraints.fixed(viewportSize.width, rowHeight))
            }
            state.scrollState.updateGeometry(
                viewportExtent = viewportSize.height,
                contentExtent = (itemCount.toLong() * rowHeight).toIntExact(),
                origin = checkNotNull(observer),
            )
            return viewportSize
        }

        override fun layout(scope: LayoutScope) {
            val offset =
                state.scrollState
                    .metricsFor(checkNotNull(observer))
                    .offset
                    .toInt()
            for (childIndex in 0 until scope.childCount) {
                val itemIndex = visibleStart + childIndex
                val top = itemIndex * rowHeight - offset
                scope.placeChild(childIndex, IntOffset(0, top))
            }
        }

        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult =
            when {
                event is PointerEvent.Scroll || (event is PointerEvent.Drag && event.button === PointerButton.Primary && dragScrollOptions is DragScrollOptions.Enabled) -> {
                    val delta = if (event is PointerEvent.Scroll) event.deltaY * scrollRate.toDouble() else -(event as PointerEvent.Drag).deltaY
                    if (delta.isFinite()) {
                        state.scrollState.scrollBy(delta, checkNotNull(observer))
                        rememberCurrentAnchor()
                    }
                    requestBoundaryItems(delta)
                    invalidate(DirtyMask.of(DirtyPhase.Measure))
                    InputResult.Consumed
                }

                else -> {
                    InputResult.Ignored
                }
            }

        override val dragScrollOptions: DragScrollOptions
            get() = state.scrollState.dragScroll

        override val dragScrollIdentity: Any
            get() = state

        override val canDragScroll: Boolean
            get() = state.scrollState.metricsFor(checkNotNull(observer)).canScroll

        override fun scrollByDrag(delta: Double): Double {
            val previous = state.scrollState.metricsFor(checkNotNull(observer)).offset
            state.scrollState.scrollBy(delta, checkNotNull(observer))
            rememberCurrentAnchor()
            requestBoundaryItems(delta)
            invalidate(DirtyMask.of(DirtyPhase.Measure))
            return state.scrollState.metricsFor(checkNotNull(observer)).offset - previous
        }

        override fun onPointerGesture(
            gesture: PointerGesture,
            localPosition: IntOffset,
        ): InputResult =
            if (gesture is PointerGesture.Pan && dragScrollOptions is DragScrollOptions.Enabled) {
                onPointerEvent(PointerEvent.Scroll(gesture.position, 0.0, -gesture.deltaY / scrollRate), localPosition)
            } else {
                InputResult.Ignored
            }

        override fun jump(target: VirtualListJump<Any>): Boolean {
            val index =
                when (target) {
                    is VirtualListJump.Index -> target.value.takeIf { value -> value < itemCount }
                    is VirtualListJump.Key -> resolveIndex(target.value, itemCount)
                } ?: return false
            state.scrollState.scrollTo((index.toLong() * rowHeight).toIntExact().toDouble())
            return true
        }

        override fun prepareRefresh(): (() -> Unit)? {
            val nextItemCount = itemCountProvider()
            if (nextItemCount < 0) return null
            val nextContentExtent = (nextItemCount.toLong() * rowHeight).toIntExact()
            val nextAnchorIndex = anchorKey?.let { key -> indexOfKey(key, nextItemCount) }
            if (nextAnchorIndex != null && (nextAnchorIndex in 0 until nextItemCount).not()) return null
            val nextAnchorOffset =
                nextAnchorIndex?.let { index ->
                    (index.toLong() * rowHeight).toIntExact().toDouble() + anchorIntraRowOffset
                }
            return {
                itemCount = nextItemCount
                clearCachedChildren()
                val currentObserver = checkNotNull(observer)
                state.scrollState.updateGeometry(
                    viewportExtent = viewportSize.height,
                    contentExtent = nextContentExtent,
                    origin = currentObserver,
                )
                if (nextAnchorOffset != null) {
                    state.scrollState.scrollTo(nextAnchorOffset, currentObserver)
                }
                rememberCurrentAnchor()
                invalidate(DirtyMask.of(DirtyPhase.Measure))
            }
        }

        override fun attach() {
            observer = observeScrollState()
            attached = true
            state.attach(this)
        }

        override fun detach() {
            if (attached) state.detach(this)
            attached = false
            observer?.close()
            observer = null
            clearCachedChildren()
        }

        override fun sessionAttached() {
            invalidate(DirtyMask.of(DirtyPhase.Measure))
        }

        override fun sessionDetached() {
            clearCachedChildren()
        }

        override fun dispose() {
            if (attached) state.detach(this)
            attached = false
            observer?.close()
            observer = null
            clearCachedChildren()
            clearAnchor()
        }

        /**
         * Replaces the source snapshot and viewport policy while retaining navigation state.
         */
        internal fun update(current: VirtualListElement): DirtyMask {
            val stateChanged = state !== current.state
            val nextItemCount = validateItemCount(current.initialItemCount)
            val nextContentExtent = (nextItemCount.toLong() * current.rowHeight).toIntExact()
            val retainedAnchor = anchorKey
            val nextAnchorIndex =
                if (stateChanged) {
                    null
                } else {
                    retainedAnchor?.let { key -> resolveIndex(key, nextItemCount, current.indexOfKey) }
                }
            val nextAnchorOffset =
                nextAnchorIndex?.let { index ->
                    (index.toLong() * current.rowHeight).toIntExact().toDouble() + anchorIntraRowOffset
                }
            if (stateChanged && attached) {
                state.detach(this)
                observer?.close()
                observer = null
            }
            state = current.state
            itemCount = nextItemCount
            itemCountProvider = current.itemCount
            itemAt = current.itemAt
            keyAt = current.keyAt
            indexOfKey = current.indexOfKey
            itemContent = current.itemContent
            requestedViewportSize = current.viewportSize
            viewportSize = current.viewportSize ?: viewportSize
            rowHeight = current.rowHeight
            scrollRate = current.scrollRate
            canLoadLeading = current.canLoadLeading
            canLoadTrailing = current.canLoadTrailing
            actions = current.actions
            clearCachedChildren()
            if (stateChanged && attached) {
                observer = observeScrollState()
                state.attach(this)
                rememberCurrentAnchor()
            } else if (attached) {
                val currentObserver = checkNotNull(observer)
                state.scrollState.updateGeometry(
                    viewportExtent = viewportSize.height,
                    contentExtent = nextContentExtent,
                    origin = currentObserver,
                )
                if (nextAnchorOffset != null) {
                    state.scrollState.scrollTo(nextAnchorOffset, currentObserver)
                }
                rememberCurrentAnchor()
            }
            return DirtyMask.of(DirtyPhase.Measure)
        }

        private fun requestBoundaryItems(delta: Double) {
            val visibleRows = (viewportSize.height - 1) / rowHeight + 1
            val suggested = maxOf(visibleRows, LOAD_REQUEST_MINIMUM)
            val firstVisible = (state.scrollState.metricsFor(checkNotNull(observer)).offset / rowHeight.toDouble()).toInt()
            if (delta < 0.0 && canLoadLeading && firstVisible <= LOAD_THRESHOLD_ROWS) {
                rememberCurrentAnchor()
                actions.dispatch(uiSession, ComponentActions.LeadingItemsRequested, ListLoadRequest(suggested))
            }
            val lastVisible = minOf(itemCount - 1, firstVisible + visibleRows - 1)
            if (0.0 < delta && canLoadTrailing && itemCount - 1 - lastVisible <= LOAD_THRESHOLD_ROWS) {
                rememberCurrentAnchor()
                actions.dispatch(uiSession, ComponentActions.TrailingItemsRequested, ListLoadRequest(suggested))
            }
        }

        private fun observeScrollState(): ScrollStateObserver =
            state.scrollState.observeViewport {
                rememberCurrentAnchor()
                invalidate(DirtyMask.of(DirtyPhase.Measure))
            }

        private fun rememberCurrentAnchor() {
            if (itemCount == 0) {
                clearAnchor()
                return
            }
            val offset = state.scrollState.metricsFor(checkNotNull(observer)).offset
            val first = (offset / rowHeight.toDouble()).toInt().coerceIn(0, itemCount - 1)
            rememberAnchor(first, offset)
        }

        private fun rememberAnchor(
            index: Int,
            offset: Double,
        ) {
            anchorKey = keyAt(index)
            anchorIntraRowOffset = offset - (index.toLong() * rowHeight).toIntExact().toDouble()
        }

        private fun clearAnchor() {
            anchorKey = null
            anchorIntraRowOffset = 0.0
        }

        private fun clearCachedChildren() {
            visibleStart = 0
            cachedStart = 0
            cachedEndExclusive = 0
            cachedChildren = emptyList()
            cachedRows = emptyList()
        }

        /**
         * Derived current-window declaration and its immutable input identity, never an authoritative source snapshot.
         * The index is implicit in cachedStart plus list position; replacement/refresh clears the whole definition epoch.
         */
        private class CachedRow(
            val item: Any,
            val key: Any,
            val element: Element,
            val reusable: Boolean,
        )

        private fun resolveIndex(
            target: Any,
            sampledCount: Int,
            resolver: (Any, Int) -> Int? = indexOfKey,
        ): Int? {
            val resolved = resolver(target, sampledCount) ?: return null
            return resolved.takeIf { it in 0 until sampledCount }
        }

        private fun validateItemCount(value: Int): Int {
            require(0 <= value) { "VirtualList item count must be non-negative." }
            return value
        }
    }

    /**
     * Owns the stable element type and local source validation.
     */
    companion object {
        private const val OVERSCAN_ROWS = 1
        private const val LOAD_THRESHOLD_ROWS = 2
        private const val LOAD_REQUEST_MINIMUM = 8
        private val TYPE: ElementType<VirtualListElement, Node> =
            ElementType(
                elementClass = VirtualListElement::class,
                nodeClass = Node::class,
                validateLocal = { element ->
                    require(0 <= element.initialItemCount) { "VirtualList item count must be non-negative." }
                    element.viewportSize?.let { size ->
                        require(0 < size.width && 0 < size.height) { "VirtualList viewport size must be positive." }
                    }
                    require(0 < element.rowHeight) { "VirtualList row height must be positive." }
                    require(0 < element.scrollRate) { "VirtualList scroll rate must be positive." }
                    require(element.children.isEmpty()) { "VirtualList declarative children must be dynamically materialized." }
                },
                createNode = { element -> Node(element) },
                updateNode = { _, current, node -> node.update(current) },
            )
    }
}

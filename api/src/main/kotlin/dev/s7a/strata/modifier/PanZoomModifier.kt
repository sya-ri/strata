package dev.s7a.strata.modifier

import dev.s7a.strata.component.PanZoomFit
import dev.s7a.strata.component.PanZoomMetrics
import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerGesture
import dev.s7a.strata.internal.requireUiArgument
import dev.s7a.strata.layout.LayoutScope
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.ModifierNode
import dev.s7a.strata.node.PointerButtonFilterNode
import dev.s7a.strata.node.PointerCaptureNode
import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.projection.DeclarationProjection
import dev.s7a.strata.projection.ProjectionPanZoomBinding
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.math.exp
import kotlin.math.ln

/**
 * Owns retained pointer gesture state for [panZoom].
 *
 * Description values retain the caller-owned [PanZoomState] without acquiring it.
 * The retained node uses the generic pointer-capture contract and mutates state synchronously on the tree owner thread.
 */
internal object PanZoomModifier {
    /**
     * Immutable input policy for one pan-and-zoom modifier entry.
     *
     * @property state caller-owned transform mutated by accepted gestures.
     * @property panButton typed button that begins a captured pan.
     * @property zoomStep finite factor applied for one logical scroll unit.
     */
    internal data class Element(
        val state: PanZoomState,
        val panButton: PointerButton,
        val zoomStep: Double,
        val viewport: Viewport? = null,
    ) : ModifierElement {
        init {
            validateZoomStep(zoomStep)
        }

        override val type: ModifierNodeType<*, *>
            get() = TYPE

        override val projection: DeclarationProjection<*>
            get() =
                DeclarationProjection(BuiltinProjection.PanZoom.type, this) { element, scope ->
                    val button =
                        when (val button = element.panButton) {
                            PointerButton.Primary -> 0L
                            PointerButton.Secondary -> 1L
                            PointerButton.Middle -> 2L
                            is PointerButton.Auxiliary -> button.index.toLong() + 3L
                        }
                    ProjectionValue.Sequence(
                        listOf(
                            ProjectionPanZoomBinding.project(scope, element.state),
                            ProjectionValue.Real(element.state.minimumZoom),
                            ProjectionValue.Real(element.state.maximumZoom),
                            ProjectionValue.Integer(button),
                            ProjectionValue.Real(element.zoomStep),
                        ),
                    )
                }
    }

    /**
     * Image geometry shared by a declaration and its input modifiers. Allocation belongs to the retained node.
     */
    internal data class Viewport(
        val bounds: LongRect,
        val fit: PanZoomFit,
    )

    /**
     * Binds matching navigation controls to this view without modifying the caller's reusable chain.
     */
    @OptIn(InternalStrataRuntimeApi::class)
    internal fun bindViewport(
        modifier: Modifier,
        state: PanZoomState,
        bounds: LongRect,
        fit: PanZoomFit,
    ): Modifier {
        val elements = modifier.elements()
        if (elements.none { it is Element && it.state === state }) return modifier
        val viewport = Viewport(bounds, fit)
        return ModifierChain(elements.map { if (it is Element && it.state === state) it.copy(viewport = viewport) else it })
    }

    /**
     * Retains whether this entry began the currently captured pan gesture.
     *
     * Press, drag, release, cancellation, and updates are serialized by the owning tree thread.
     * The node owns no rendering resources and invalidates no phases because observers of [PanZoomState] own presentation invalidation.
     *
     * @param initial initial immutable state and input policy.
     */
    internal class Node(
        initial: Element,
    ) : ModifierNode(),
        PointerCaptureNode,
        PointerButtonFilterNode {
        private var element: Element = initial
        private var capturedButton: PointerButton? = null
        private var size = IntSize.Zero
        private val view: PanZoomMetrics
            get() {
                val viewport = element.viewport ?: return element.state.metrics
                return element.state.forInput(viewport.bounds, size, viewport.fit)
            }

        override fun layout(scope: LayoutScope) {
            size = scope.size
            if (size.width == 0 || size.height == 0) capturedButton = null
            super.layout(scope)
        }

        override fun onPointerGesture(
            gesture: PointerGesture,
            localPosition: IntOffset,
        ): InputResult {
            val state = element.state
            val metrics = view
            when (gesture) {
                is PointerGesture.Pan -> {
                    pan(gesture.deltaX, gesture.deltaY, metrics)
                }

                is PointerGesture.Zoom -> {
                    state.zoomFrom(
                        metrics,
                        (metrics.zoom * gesture.factor).coerceIn(state.minimumZoom, state.maximumZoom),
                        if (metrics.geometryKnown) DoubleOffset(localPosition.x.toDouble(), localPosition.y.toDouble()) else null,
                    )
                }
            }
            return InputResult.Consumed
        }

        override fun onPointerCaptureAcquired(button: PointerButton) {
            check(button == element.panButton && capturedButton == null) { "Pan-and-zoom capture was acquired for an unexpected gesture." }
            capturedButton = button
        }

        override fun acceptsPointerPress(button: PointerButton): Boolean = button == element.panButton && capturedButton == null

        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult =
            when (event) {
                is PointerEvent.Press -> if (acceptsPointerPress(event.button)) InputResult.Consumed else InputResult.Ignored
                is PointerEvent.Drag -> continuePan(event)
                is PointerEvent.Release -> endPan(event)
                is PointerEvent.Scroll -> zoom(event, localPosition)
                is PointerEvent.Move -> InputResult.Ignored
            }

        override fun onPointerCaptureCancelled(button: PointerButton) {
            if (capturedButton == button) capturedButton = null
        }

        /**
         * Replaces state and input policy without interrupting a capture already owned by this retained entry.
         *
         * @param current incoming immutable description.
         * @return no dirty phases because this modifier only handles input against live state.
         */
        internal fun update(current: Element): DirtyMask {
            element = current
            return DirtyMask.None
        }

        private fun continuePan(event: PointerEvent.Drag): InputResult {
            if (capturedButton != event.button) return InputResult.Ignored
            pan(event.deltaX, event.deltaY, view)
            return InputResult.Consumed
        }

        private fun pan(
            deltaX: Double,
            deltaY: Double,
            metrics: PanZoomMetrics,
        ) {
            val scale = metrics.scale
            val x = (-deltaX / scale).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE)
            val y = (-deltaY / scale).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE)
            element.state.panFrom(metrics, DoubleOffset(x, y))
        }

        private fun endPan(event: PointerEvent.Release): InputResult {
            if (capturedButton != event.button) return InputResult.Ignored
            capturedButton = null
            return InputResult.Consumed
        }

        private fun zoom(
            event: PointerEvent.Scroll,
            localPosition: IntOffset,
        ): InputResult {
            if (event.deltaY == 0.0) return InputResult.Ignored
            val state = element.state
            val metrics = view
            val current = metrics.zoom
            val minimumLog = ln(state.minimumZoom)
            val maximumLog = ln(state.maximumZoom)
            val requestedLog = ln(current) - event.deltaY * ln(element.zoomStep)
            val requested =
                when {
                    requestedLog <= minimumLog -> state.minimumZoom
                    maximumLog <= requestedLog -> state.maximumZoom
                    else -> exp(requestedLog)
                }
            val anchor =
                if (metrics.geometryKnown) {
                    DoubleOffset(localPosition.x.toDouble(), localPosition.y.toDouble())
                } else {
                    null
                }
            state.zoomFrom(metrics, requested, anchor)
            return InputResult.Consumed
        }
    }

    /**
     * Referential token shared only by pan-and-zoom modifiers.
     */
    internal val TYPE: ModifierNodeType<Element, Node> =
        ModifierNodeType(
            elementClass = Element::class,
            nodeClass = Node::class,
            validateLocal = { element -> validateZoomStep(element.zoomStep) },
            createNode = { element -> Node(element) },
            updateNode = { _, current, node -> node.update(current) },
        )

    private fun validateZoomStep(value: Double) {
        requireUiArgument(value.isFinite() && 1.0 < value, "Pan-and-zoom scroll step must be finite and greater than one.")
    }
}

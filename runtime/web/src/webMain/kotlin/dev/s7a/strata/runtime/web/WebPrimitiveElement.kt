package dev.s7a.strata.runtime.web

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.LayoutScope
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.FocusTargetNode
import dev.s7a.strata.node.LayoutNode
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.SemanticsNode
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Immutable native presentation description; node allocation assigns stable identity independently of reevaluation.
 * The supplied allocator belongs to one host and contains no application state or callback.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class WebPrimitiveElement(
    val presentation: WebPresentation,
    val naturalSize: IntSize,
    val allocateIdentity: () -> Int,
    modifier: Modifier,
    key: ElementKey<*>?,
    indicator: Element? = null,
) : Element(key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional, TYPES.getValue(presentation.kind), children = listOfNotNull(indicator), modifier = modifier) {
    /**
     * Retains one DOM identity, updating immutable presentation and releasing text at disposal.
     */
    internal class Node(
        initial: WebPrimitiveElement,
    ) : RetainedNode(),
        MeasureNode,
        LayoutNode,
        PaintNode,
        SemanticsNode,
        FocusTargetNode,
        LifecycleNode {
        private val identity = initial.allocateIdentity()
        private var presentation: WebPresentation? = initial.presentation.copy(identity = identity)
        private var naturalSize = initial.naturalSize
        private var focused = false
        override val acceptsFocus: Boolean get() = presentation?.let { it.kind == WebPresentation.Kind.Button && it.enabled } == true

        override fun onFocusChanged(focused: Boolean) {
            this.focused = focused
            presentation = presentation?.copy(focused = focused)
            invalidate(DirtyMask.of(DirtyPhase.Paint))
        }

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            val size = constraints.constrain(naturalSize)
            if (scope.childCount == 1) scope.measureChild(0, Constraints(maxWidth = size.width, maxHeight = size.height))
            return size
        }

        override fun layout(scope: LayoutScope) {
            if (scope.childCount == 1) {
                val indicator = scope.measuredChildSize(0)
                scope.placeChild(0, IntOffset((scope.size.width - indicator.width) / 2, scope.size.height - indicator.height))
            }
        }

        override fun paint(scope: PaintScope) {
            val size = scope.size
            if (0 < size.width && 0 < size.height) {
                scope.drawPlatform(checkNotNull(presentation), IntRect(0, 0, size.width, size.height))
            }
        }

        override fun semantics(scope: SemanticsScope) {
            val current = checkNotNull(presentation)
            scope.emit(
                Semantics(
                    label = if (current.kind == WebPresentation.Kind.Progress) null else UiText.Literal(current.label),
                    value = current.progress?.let { UiText.Literal(current.label) },
                    role = current.kind.role,
                    selected = current.selected,
                    disabled = current.enabled.not(),
                ),
            )
        }

        override fun attach() = Unit

        override fun detach() = Unit

        override fun dispose() {
            presentation = null
        }

        /**
         * Applies a reconciled snapshot on the owner agent without changing the DOM identity.
         */
        fun update(current: WebPrimitiveElement): DirtyMask {
            val next = current.presentation.copy(identity = identity, focused = focused)
            val previous = presentation
            var dirty = DirtyMask.None
            if (naturalSize != current.naturalSize) dirty += DirtyMask.of(DirtyPhase.Measure)
            if (previous != next) dirty += DirtyMask.of(DirtyPhase.Paint)
            if (previous?.label != next.label || previous.enabled != next.enabled || previous.selected != next.selected) dirty += DirtyMask.of(DirtyPhase.Semantics)
            presentation = next
            naturalSize = current.naturalSize
            return dirty
        }
    }

    /**
     * Owns the immutable element-kind token shared across host evaluations.
     */
    companion object {
        private val TYPES =
            WebPresentation.Kind.entries.associateWith {
                ElementType(
                    elementClass = WebPrimitiveElement::class,
                    nodeClass = Node::class,
                    validateLocal = { _ -> },
                    createNode = { element -> Node(element) },
                    updateNode = { _, current, node -> node.update(current) },
                )
            }
    }
}

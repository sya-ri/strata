@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.ScrollStateObserver
import dev.s7a.strata.component.TextInputAppearance
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.FocusTargetNode
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.SemanticsNode
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.semantics.SemanticsScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import org.w3c.dom.HTMLTextAreaElement
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Native editor description; only its retained node acquires state observation.
 */
internal class WebEditorElement(
    val state: WebEditorState,
    val size: IntSize,
    val enabled: Boolean,
    val style: TextStyle,
    val appearance: TextInputAppearance,
    val font: String,
    val wrap: Boolean,
    val lineSpacing: Int,
    val runtime: WebComponentRuntime,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional, if (state is WebEditorState.Area) AREA else FIELD, modifier = modifier) {
    /**
     * Owns identity, focus and its text observer until terminal release.
     */
    internal class Node(
        initial: WebEditorElement,
    ) : RetainedNode(),
        MeasureNode,
        PaintNode,
        FocusTargetNode,
        SemanticsNode,
        LifecycleNode {
        var identity: Int = initial.runtime.allocateIdentity()
            private set
        private var element: WebEditorElement? = initial
        private var subscription: AutoCloseable? = null
        private var scrollObserver: ScrollStateObserver? = null
        private var nativeOffset: Double? = null
        private var focused = false

        /**
         * Committed logical focus used to avoid redundant native acquisition.
         */
        val isFocused: Boolean get() = focused
        val state: WebEditorState get() = checkNotNull(element).state
        override val acceptsFocus: Boolean get() = element?.enabled == true
        override val requiresTextInput: Boolean get() = true

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize = constraints.constrain(checkNotNull(element).size)

        override fun paint(scope: PaintScope) {
            val current = checkNotNull(element)
            if (scope.size.width == 0 || scope.size.height == 0) return
            scope.drawPlatform(
                WebEditorPresentation(
                    identity,
                    state is WebEditorState.Area,
                    state.value,
                    state.maxLength,
                    current.enabled,
                    focused,
                    current.style,
                    current.appearance,
                    current.font,
                    current.wrap,
                    current.lineSpacing,
                ),
                IntRect(0, 0, scope.size.width, scope.size.height),
            )
        }

        override fun semantics(scope: SemanticsScope) {
            scope.emit(Semantics(value = UiText.Literal(state.value), role = if (state is WebEditorState.Area) SemanticsRole.TextArea else SemanticsRole.TextField, disabled = acceptsFocus.not()))
        }

        override fun onFocusChanged(focused: Boolean) {
            this.focused = focused
            invalidate(DirtyMask.of(DirtyPhase.Paint))
        }

        override fun attach() {
            checkNotNull(element).runtime.editors[identity] = this
            observe()
        }

        override fun detach() {
            checkNotNull(element).runtime.editors.remove(identity)
            subscription?.close()
            subscription = null
            bindViewport(false)
        }

        override fun dispose() {
            element = null
        }

        /**
         * Retains native composition only while the same document is attached.
         */
        fun update(current: WebEditorElement): DirtyMask {
            val previous = checkNotNull(element)
            val sameState =
                when (val before = previous.state) {
                    is WebEditorState.Field -> (current.state as? WebEditorState.Field)?.state === before.state
                    is WebEditorState.Area -> (current.state as? WebEditorState.Area)?.state === before.state
                }
            if (sameState) {
                element = current
            } else {
                // A late compositionend from the old DOM node must never write to the replacement document.
                detach()
                element = current
                identity = current.runtime.allocateIdentity()
                attach()
            }
            return DirtyMask.of(DirtyPhase.Measure, DirtyPhase.Paint, DirtyPhase.Semantics)
        }

        private fun observe() {
            subscription = state.observe { if (acceptsObservedChanges) invalidate(DirtyMask.of(DirtyPhase.Paint, DirtyPhase.Semantics)) }
            bindViewport(true)
        }

        /**
         * Register all attached views before the first measurement and release ranges absent from the DOM.
         */
        fun bindViewport(active: Boolean) {
            if (active.not()) {
                scrollObserver?.close()
                scrollObserver = null
                nativeOffset = null
            } else if (scrollObserver == null) {
                scrollObserver = state.scroll?.observeViewport { if (acceptsObservedChanges) invalidate(DirtyMask.of(DirtyPhase.Paint)) }
            }
        }

        /**
         * Apply the local position after insertion, when the browser has actual scroll geometry.
         * Only a changed native offset signals movement; layout rounding and delayed scroll events are echoes.
         */
        fun synchronize(
            area: HTMLTextAreaElement,
            nativeInput: Boolean,
        ) {
            val scroll = state.scroll ?: return
            val observer = scrollObserver ?: return
            val previous = scroll.metricsFor(observer)
            scroll.updateGeometry(area.clientHeight, area.scrollHeight, observer)
            if (nativeInput) {
                val offset = area.scrollTop
                if (offset != nativeOffset && offset.isFinite()) scroll.scrollTo(offset.coerceAtLeast(0.0), observer)
            } else if (area.hasAttribute("data-strata-composing").not()) {
                val target = scroll.metricsFor(observer).offset
                if (target != area.scrollTop) area.scrollTop = target
            }
            nativeOffset = area.scrollTop
            if (scroll.metricsFor(observer) != previous) invalidate(DirtyMask.of(DirtyPhase.Paint))
        }
    }

    private companion object {
        val FIELD = type()
        val AREA = type()

        fun type(): ElementType<WebEditorElement, Node> = ElementType(WebEditorElement::class, Node::class, { _ -> }, ::Node, { _, current, node -> node.update(current) })
    }
}

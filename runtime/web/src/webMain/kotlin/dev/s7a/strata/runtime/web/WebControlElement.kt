@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.ComponentStateSubscription
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.actionDispatcherFor
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.FocusTargetNode
import dev.s7a.strata.node.KeyboardInputNode
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.Node
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.PointerCaptureNode
import dev.s7a.strata.node.PointerInputNode
import dev.s7a.strata.node.SemanticsNode
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText

/**
 * Retains one native control identity across source replacement and subscribes on the browser agent.
 */
internal class WebControlElement(
    private val control: WebControl,
    private val width: Int,
    private val allocateIdentity: () -> Int,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional, TYPES.getValue(control.base.kind), modifier = modifier) {
    private val actions = modifier.actionDispatcherFor(control.source)

    init {
        require(0 < width) { "Control width must be positive." }
    }

    private open class Retained(
        initial: WebControlElement,
    ) : Node(),
        MeasureNode,
        PaintNode,
        SemanticsNode,
        PointerInputNode,
        KeyboardInputNode,
        FocusTargetNode,
        LifecycleNode {
        private val identity = initial.allocateIdentity()
        private var element: WebControlElement? = initial
        private var observer: ComponentStateSubscription? = null
        private var focused = false
        protected val current get() = checkNotNull(element)
        protected var trackWidth = initial.width
        protected var dragging = false

        override val acceptsFocus: Boolean get() = element?.control?.base?.enabled == true

        override fun onFocusChanged(focused: Boolean) {
            this.focused = focused
            invalidate(DirtyMask.of(DirtyPhase.Paint))
        }

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            val size = constraints.constrain(IntSize(current.width, 32))
            if (trackWidth != size.width || size.height == 0) dragging = false
            trackWidth = size.width
            return size
        }

        override fun paint(scope: PaintScope) {
            val size = scope.size
            if (size.width == 0 || size.height == 0) return
            val presentation = current.control.snapshot().copy(identity = identity, focused = focused)
            scope.drawPlatform(presentation, IntRect(0, 0, size.width, size.height))
        }

        override fun semantics(scope: SemanticsScope) {
            val presentation = current.control.snapshot()
            val label = UiText.Literal(presentation.label)
            val value = if (current.control is WebControl.Cycle) label else presentation.slider?.let { UiText.Literal(it.value.toString()) }
            scope.emit(Semantics(label, presentation.kind.role, value = value, checked = presentation.checked, disabled = presentation.enabled.not()))
        }

        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult {
            val control = current.control
            if (acceptsFocus.not()) return InputResult.Ignored
            val key =
                when {
                    event is PointerEvent.Press && event.button === PointerButton.Primary -> {
                        KeyCode.Enter
                    }

                    event is PointerEvent.Scroll && event.deltaY != 0.0 && control is WebControl.Cycle && control.scrollEnabled -> {
                        if (event.deltaY < 0.0) KeyCode.Left else KeyCode.Right
                    }

                    else -> {
                        return InputResult.Ignored
                    }
                }
            return control.press(key, uiSession, current.actions)
        }

        override fun onKeyboardEvent(event: KeyboardEvent): InputResult {
            if (acceptsFocus.not() || event !is KeyboardEvent.Press) return InputResult.Ignored
            return current.control.press(event.key, uiSession, current.actions)
        }

        override fun attach() {
            observeSource()
        }

        private fun observeSource() {
            observer = current.control.observe { if (acceptsObservedChanges) invalidate(presentationDirty) }
        }

        override fun detach() {
            dragging = false
            observer?.close()
            observer = null
        }

        override fun dispose() {
            element = null
        }

        fun update(next: WebControlElement): DirtyMask {
            val previous = current
            element = next
            if (previous.control.source !== next.control.source) {
                dragging = false
                observer?.close()
                observeSource()
            }
            if (acceptsFocus.not()) dragging = false
            return if (previous.width == next.width) presentationDirty else presentationDirty + DirtyMask.of(DirtyPhase.Measure)
        }
    }

    private class SliderNode(
        initial: WebControlElement,
    ) : Retained(initial),
        PointerCaptureNode {
        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult {
            if (acceptsFocus.not()) return InputResult.Ignored
            if (event is PointerEvent.Release && dragging && event.button === PointerButton.Primary) {
                dragging = false
                return InputResult.Consumed
            }
            val start = event is PointerEvent.Press && event.button === PointerButton.Primary
            val move = event is PointerEvent.Drag && dragging && event.button === PointerButton.Primary
            if ((start || move).not()) return InputResult.Ignored
            if (1 < trackWidth) {
                val fraction = localPosition.x.toDouble() / (trackWidth - 1)
                (current.control as WebControl.Slider).move(fraction, uiSession, current.actions)
            }
            return InputResult.Consumed
        }

        override fun onPointerCaptureAcquired(button: PointerButton) {
            dragging = true
        }

        override fun onPointerCaptureCancelled(button: PointerButton) {
            dragging = false
        }
    }

    private companion object {
        private val presentationDirty = DirtyMask.of(DirtyPhase.Paint, DirtyPhase.Semantics)
        private val TYPES =
            listOf(WebPresentation.Kind.Checkbox, WebPresentation.Kind.CycleButton, WebPresentation.Kind.Slider).associateWith {
                ElementType(
                    elementClass = WebControlElement::class,
                    nodeClass = Retained::class,
                    validateLocal = {},
                    createNode = { element -> if (element.control is WebControl.Slider) SliderNode(element) else Retained(element) },
                    updateNode = { _, current, node -> node.update(current) },
                )
            }
    }
}

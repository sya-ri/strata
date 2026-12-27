@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.web

import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.KeyboardModifiers
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.runtime.spi.RuntimeUiSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.Node
import org.w3c.dom.events.CompositionEvent
import org.w3c.dom.events.Event
import org.w3c.dom.events.EventListener
import org.w3c.dom.events.EventTarget
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.WheelEvent
import kotlin.math.floor
import org.w3c.dom.events.KeyboardEvent as DomKey

/**
 * Owns delegated native input listeners; every state write runs through the host transaction.
 */
@Suppress("TooManyFunctions") // One owner installs and releases the native listener set.
internal class WebInputEvents(
    private val root: HTMLElement,
    private val session: RuntimeUiSession,
    private var runtime: WebComponentRuntime?,
    private val transaction: (() -> Unit) -> Unit,
) : AutoCloseable {
    private val listeners = LinkedHashMap<WebDomEvent, EventListener>()
    private val originalTabIndex = root.getAttribute("tabindex")
    private val originalTouchAction = root.style.getPropertyValue("touch-action")
    private val touchPriority = root.style.getPropertyPriority("touch-action")
    private var started = false
    private var pressed: Press? = null
    private var spaceHandled = false
    private val blur = nativeListener { transaction { reset() } }
    private val outsideRelease =
        nativeListener { event ->
            // An unconsumed press does not take capture and may end over an unrelated element.
            val held = pressed ?: return@nativeListener
            val mouse = event as? MouseEvent ?: return@nativeListener
            if (held.id == pointerId(event) && held.button == mouse.pointerButton()) pressed = null
        }
    private val windowFocus =
        nativeListener {
            val target = root.ownerDocument?.activeElement as? HTMLElement ?: return@nativeListener
            if (root.contains(target).not()) return@nativeListener
            transaction {
                val identity = target.getAttribute("data-strata-owner")?.toLongOrNull()
                if (identity != null) {
                    session.focusSemantics(identity)
                } else if (target.hasAttribute("data-strata-editor")) {
                    focusEditor(target)
                }
            }
        }
    private val touch =
        WebTouchGestures(root, session) { position ->
            root.focus()
            session.dispatchPointer(PointerEvent.Press(position, PointerButton.Primary))
            session.dispatchPointer(PointerEvent.Release(position, PointerButton.Primary))
        }

    /**
     * Installs only after initial markup has been validated and painted.
     */
    fun start() {
        started = true
        root.tabIndex = -1
        root.style.setProperty("touch-action", "none")
        listen(WebDomEvent.PointerDown, ::pointer)
        listen(WebDomEvent.PointerMove, ::pointer)
        listen(WebDomEvent.PointerLeave, ::pointer)
        listen(WebDomEvent.PointerUp, ::pointer)
        listen(WebDomEvent.PointerCancel, ::cancelPointer)
        listen(WebDomEvent.LostCapture, ::cancelPointer)
        listen(WebDomEvent.Wheel, ::wheel)
        listen(WebDomEvent.KeyDown, ::keyboard)
        listen(WebDomEvent.KeyUp, ::keyboard)
        listen(WebDomEvent.Click, ::click)
        listen(WebDomEvent.Input, ::input)
        listen(WebDomEvent.BeforeInput, ::beforeInput)
        listen(WebDomEvent.CompositionStart, ::composition)
        listen(WebDomEvent.CompositionUpdate, ::composition)
        listen(WebDomEvent.CompositionEnd, ::composition)
        listen(WebDomEvent.FocusIn, ::focus)
        listen(WebDomEvent.FocusOut, { reset() })
        listen(WebDomEvent.Scroll, ::scroll, capture = true)
        window.addEventListener("blur", blur)
        window.addEventListener(WebDomEvent.PointerUp.nativeName, outsideRelease)
        window.addEventListener("focus", windowFocus)
    }

    override fun close() {
        listeners.forEach { (type, listener) -> root.removeEventListener(type.nativeName, listener, type == WebDomEvent.Scroll) }
        listeners.clear()
        window.removeEventListener("blur", blur)
        window.removeEventListener(WebDomEvent.PointerUp.nativeName, outsideRelease)
        window.removeEventListener("focus", windowFocus)
        if (started) {
            started = false
            if (originalTabIndex == null) root.removeAttribute("tabindex") else root.setAttribute("tabindex", originalTabIndex)
            root.style.setProperty("touch-action", originalTouchAction, touchPriority)
        }
        releasePointer()
        spaceHandled = false
        runtime = null
        touch.close()
    }

    /**
     * Captures native editor geometry after layout has completed, outside retained frame phases.
     */
    fun synchronizeEditors() {
        val editors = runtime?.editors?.values ?: return
        if (editors.none { it.state is WebEditorState.Area }) return
        val visible = mutableMapOf<WebEditorElement.Node, HTMLTextAreaElement>()
        val elements = root.querySelectorAll("textarea[data-strata-editor]")
        for (index in 0 until elements.length) {
            val area = elements.item(index) as? HTMLTextAreaElement ?: continue
            if (area.isConnected) node(area)?.let { visible[it] = area }
        }
        session.dispatchAction {
            editors.forEach { it.bindViewport(it in visible) }
            visible.forEach { (node, area) -> node.synchronize(area, nativeInput = false) }
        }
    }

    private fun listen(
        type: WebDomEvent,
        action: (Event) -> Unit,
        capture: Boolean = false,
    ) {
        val listener =
            nativeListener { event ->
                if (type == WebDomEvent.FocusOut) {
                    val related = relatedTarget(event) as? Node
                    // Let focusin complete an internal transfer before a frame can restore the preceding owner.
                    if (related != null && root.contains(related)) return@nativeListener
                }
                transaction { action(event) }
            }
        listeners[type] = listener
        root.addEventListener(type.nativeName, listener, capture)
    }

    private fun position(event: MouseEvent): IntOffset {
        val bounds = root.getBoundingClientRect()
        val scaleX = if (bounds.width == 0.0) 1.0 else root.clientWidth / bounds.width
        val scaleY = if (bounds.height == 0.0) 1.0 else root.clientHeight / bounds.height
        return IntOffset(floor((event.clientX - bounds.left) * scaleX).toInt(), floor((event.clientY - bounds.top) * scaleY).toInt())
    }

    private fun pointer(event: Event) {
        val mouse = event as? MouseEvent ?: return
        val held = pressed
        val id = pointerId(event)
        if (held != null && held.id != id) return
        val at = position(mouse)
        if (editor(event) == null && touch.handle(event, at)) return
        if (touch.active) return
        val translated = mouse.translatePointer(id, at) ?: return
        deliverPointer(event, translated, id)
    }

    private fun MouseEvent.translatePointer(
        id: Int?,
        at: IntOffset,
    ): PointerEvent? {
        val held = pressed
        val type = WebDomEvent.decode(this.type)
        if (type == WebDomEvent.PointerMove || type == WebDomEvent.PointerLeave) return held?.drag(at) ?: PointerEvent.Move(at)
        val button = pointerButton()
        if (held != null && held.button != button) return null
        if (type == WebDomEvent.PointerUp) {
            pressed = null
            return PointerEvent.Release(at, button)
        }
        pressed = Press(id, button, at)
        if (editor(this) == null) root.focus()
        return PointerEvent.Press(at, button)
    }

    private fun deliverPointer(
        event: Event,
        translated: PointerEvent,
        id: Int?,
    ) {
        val result = session.dispatchPointer(translated)
        if (result != InputResult.Consumed || editor(event) != null) return
        event.preventDefault()
        if (translated !is PointerEvent.Press) return
        if (id != null && event.isTrusted && root.isConnected) {
            capture(root, id)
        }
    }

    private fun MouseEvent.pointerButton(): PointerButton =
        when (val code = button.toInt()) {
            0 -> PointerButton.Primary
            1 -> PointerButton.Middle
            2 -> PointerButton.Secondary
            else -> PointerButton.Auxiliary(maxOf(0, code))
        }

    private fun cancelPointer(event: Event) {
        val id = pointerId(event)
        val held = pressed
        if (held != null && held.id == id) reset() else touch.cancel(id)
    }

    private fun releasePointer() {
        val id = pressed?.id
        pressed = null
        if (id != null && hasCapture(root, id)) releaseCapture(root, id)
    }

    private class Press(
        val id: Int?,
        val button: PointerButton,
        private var previous: IntOffset,
    ) {
        fun drag(at: IntOffset): PointerEvent.Drag {
            val last = previous
            previous = at
            return PointerEvent.Drag(at, button, at.x.toDouble() - last.x, at.y.toDouble() - last.y)
        }
    }

    private fun wheel(event: Event) {
        val wheel = event as? WheelEvent ?: return
        if (editor(event) != null) return
        val unit =
            when (wheel.deltaMode) {
                1 -> 1.0
                2 -> root.clientHeight / 9.0
                else -> 1.0 / 9.0
            }
        if (wheel.deltaX.isFinite().not() || wheel.deltaY.isFinite().not()) return
        val dx = (wheel.deltaX * unit).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE)
        val dy = (wheel.deltaY * unit).coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE)
        if (session.dispatchPointer(PointerEvent.Scroll(position(wheel), dx, dy)) == InputResult.Consumed) event.preventDefault()
    }

    private fun keyboard(event: Event) {
        val key = event as? DomKey ?: return
        val code = WebKeyCodes.decode(key.code)
        val down = WebDomEvent.decode(event.type) == WebDomEvent.KeyDown
        val handledRelease = code == KeyCode.Space && down.not() && spaceHandled
        if (code == KeyCode.Space) spaceHandled = false
        if (key.isComposing || editor(event)?.hasAttribute("data-strata-composing") == true) return
        val modifiers = KeyboardModifiers(key.shiftKey, key.ctrlKey, key.altKey, key.metaKey)
        val translated = if (down) KeyboardEvent.Press(code, 0, modifiers) else KeyboardEvent.Release(code, 0, modifiers)
        val consumed = session.dispatchKeyboard(translated) == InputResult.Consumed
        if (code == KeyCode.Space && down) spaceHandled = consumed
        // A tap can leave the native button active. Space release would then synthesize a second click.
        if (consumed || handledRelease) event.preventDefault()
    }

    private fun focus(event: Event) {
        val target = event.target as? HTMLElement ?: return
        val identity = target.getAttribute("data-strata-owner")?.toLongOrNull()
        if (identity != null) {
            session.focusSemantics(identity)
        } else if (editor(event) != null) {
            focusEditor(target)
        }
    }

    private fun click(event: Event) {
        val mouse = event as? MouseEvent ?: return
        if (mouse.detail != 0) return
        val target = event.target as? HTMLElement ?: return
        val identity = target.getAttribute("data-strata-owner")?.toLongOrNull() ?: return
        if (editor(event) != null || session.focusSemantics(identity) != InputResult.Consumed) return
        event.preventDefault()
        val result = session.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Enter, 0))
        session.dispatchKeyboard(KeyboardEvent.Release(KeyCode.Enter, 0))
        if (result == InputResult.Ignored) {
            val bounds = target.getBoundingClientRect()
            val outer = root.getBoundingClientRect()
            val x = (bounds.left - outer.left + bounds.width / 2) * root.clientWidth / outer.width
            val y = (bounds.top - outer.top + bounds.height / 2) * root.clientHeight / outer.height
            val at = IntOffset(floor(x).toInt(), floor(y).toInt())
            session.dispatchPointer(PointerEvent.Press(at, PointerButton.Primary))
            session.dispatchPointer(PointerEvent.Release(at, PointerButton.Primary))
        }
    }

    private fun focusEditor(target: HTMLElement) {
        if (node(target)?.isFocused == true) return
        val bounds = target.getBoundingClientRect()
        val outer = root.getBoundingClientRect()
        val at = IntOffset((bounds.left - outer.left + bounds.width / 2).toInt(), (bounds.top - outer.top + bounds.height / 2).toInt())
        session.focusAt(at)
    }

    private fun beforeInput(event: Event) {
        val target = editor(event) ?: return
        target.removeAttribute("data-strata-beforeinput")
        if (target.hasAttribute("data-strata-composing")) return
        if (editable(target).not()) {
            event.preventDefault()
            return
        }
        val text = inputData(event) ?: return
        if (committedWebText("", text).any { session.dispatchTextInput(it) == InputResult.Consumed }) {
            event.preventDefault()
        } else {
            target.setAttribute("data-strata-beforeinput", "")
        }
    }

    private fun input(event: Event) {
        val target = editor(event) ?: return
        if (target.hasAttribute("data-strata-composing")) return
        val node = node(target) ?: return
        val before = node.state.value
        val enabled = editable(target)
        session.dispatchAction { node.state.commit(target, enabled) }
        if (enabled.not()) return
        val after = node.state.value
        if (target.hasAttribute("data-strata-beforeinput").not()) committedWebText(before, after).forEach(session::dispatchTextInput)
        target.removeAttribute("data-strata-beforeinput")
        scroll(event)
    }

    private fun composition(event: Event) {
        val target = editor(event) ?: return
        if (editable(target).not()) {
            input(event)
            return
        }
        if (WebDomEvent.decode(event.type) == WebDomEvent.CompositionEnd) {
            target.removeAttribute("data-strata-composing")
            input(event)
            session.dispatchTextInput(TextInputEvent.Preedit("", 0, emptyList(), -1))
        } else {
            target.setAttribute("data-strata-composing", "")
            val text = (event as? CompositionEvent)?.data.orEmpty()
            session.dispatchTextInput(TextInputEvent.Preedit(text, text.length, if (text.isEmpty()) emptyList() else listOf(text), if (text.isEmpty()) -1 else 0))
        }
    }

    private fun scroll(event: Event) {
        val target = editor(event) as? HTMLTextAreaElement ?: return
        val node = node(target) ?: return
        session.dispatchAction { node.synchronize(target, nativeInput = true) }
    }

    private fun editable(target: HTMLElement): Boolean = node(target)?.acceptsFocus == true && target.hasAttribute("inert").not()

    private fun editor(event: Event): HTMLElement? = (event.target as? HTMLElement)?.takeIf { it.hasAttribute("data-strata-editor") }

    private fun node(element: HTMLElement): WebEditorElement.Node? = element.getAttribute("data-strata-editor")?.toIntOrNull()?.let { runtime?.editors?.get(it) }

    private fun reset() {
        releasePointer()
        spaceHandled = false
        touch.close()
        session.resetInputState()
    }
}

private fun inputData(event: Event): String? = js("typeof event.data === 'string' ? event.data : null")

private fun relatedTarget(event: Event): EventTarget? = js("event.relatedTarget || null")

// Keep the exact JavaScript listener for removeEventListener across the Wasm boundary.
private fun nativeListener(action: (Event) -> Unit): EventListener = js("({ handleEvent: action })")

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import net.minecraft.client.Minecraft

/**
 * One client-thread crosshair shared by the world pass and native input callbacks.
 * The last submitted frame owns the hit until another frame, focus loss or retirement.
 */
internal object WorldInput {
    private var nearest: WorldTarget? = null
    private var overlay = false
    private var distance = Double.POSITIVE_INFINITY
    private var hovered: WorldTarget? = null
    private var focused: WorldTarget? = null
    private var capture: PointerButton? = null
    val hasFocus: Boolean get() = focused != null
    var textFocus: ((Boolean) -> Unit)? = null

    /**
     * A focused editor or captured target still needs the latest layout outside the field of view.
     */
    fun isFocused(target: WorldTarget?): Boolean = target != null && focused === target

    /**
     * Overlay geometry is drawn above depth-tested panels. Within a pass the nearest eligible plane
     * wins, with equal distances resolved in opening order.
     */
    fun consider(
        target: WorldTarget,
        ray: WorldRay,
        quad: WorldQuad,
    ) {
        val depth = target.project(ray, quad) ?: return
        val takesPriority = if (quad.seeThrough == overlay) depth <= distance else quad.seeThrough
        if (nearest == null || takesPriority) {
            distance = depth
            overlay = quad.seeThrough
            nearest = target
        }
    }

    /**
     * Delivers motion after all panels have committed layout, so callbacks can safely mutate the registry.
     */
    fun finishFrame() {
        if (nearest == null && hovered == null && focused == null) return
        val next = if (capture == null) nearest else hovered
        nearest = null
        distance = Double.POSITIVE_INFINITY
        if (available().not()) return
        if (hovered !== next) {
            hovered?.leave()
            hovered = next?.takeIf { it.active }
        }
        hovered?.move(capture)
    }

    /**
     * Suppresses native gameplay only for a consumed press and the corresponding physical release.
     */
    fun button(
        nativeButton: Int,
        down: Boolean,
    ): Boolean {
        if (hovered == null && focused == null) return false
        if (available().not()) return false
        val button = mapMinecraftButton(nativeButton) ?: return false
        if (down) return press(button)
        if (capture != button) return false
        capture = null
        hovered?.let { it.pointer(PointerEvent.Release(it.position, button)) }
        return true
    }

    private fun press(button: PointerButton): Boolean {
        if (capture != null) return false
        val target = hovered
        if (focused !== target) {
            focused?.reset()
            focused = null
            textFocus?.invoke(false)
        }
        if (target == null) return false
        // Text fields place the caret and acquire focus while allowing the press to bubble.
        val consumed = target.pointer(PointerEvent.Press(target.position, button)) || (button == PointerButton.Primary && target.editing)
        if (consumed && target.active && available()) {
            focused = target
            capture = button
        }
        textFocus?.invoke(focused?.editing == true)
        return consumed
    }

    /**
     * Unhandled wheel events continue into vanilla hotbar selection.
     */
    fun scroll(
        horizontal: Double,
        vertical: Double,
    ): Boolean {
        val target = hovered ?: return false
        if (available().not()) return false
        val (x, y) = mapMinecraftScroll(horizontal, vertical) ?: return false
        return target.pointer(PointerEvent.Scroll(target.position, x, y))
    }

    /**
     * Delegates navigation and editing to the focused panel. Escape exits editing before opening a menu.
     */
    fun key(event: KeyboardEvent): Boolean {
        val target = focused ?: return false
        if (available().not()) return false
        if (event is KeyboardEvent.Press && event.key == KeyCode.Escape) {
            reset()
            return true
        }
        val editing = target.editing
        val consumed = target.dispatch { dispatchKeyboard(event) }
        textFocus?.invoke(target.editing)
        // Vanilla must still clear bindings pressed before the field gained focus.
        return event is KeyboardEvent.Press && (editing || consumed)
    }

    /**
     * Only the active text editor receives committed characters and composition updates.
     */
    fun text(event: TextInputEvent): Boolean {
        val target = focused ?: return false
        return available() && target.editing && target.dispatch { dispatchTextInput(event) }
    }

    /**
     * Removes all references to a closed panel, including a close triggered by its own callback.
     */
    fun remove(target: WorldTarget) {
        if (nearest === target) {
            nearest = null
            distance = Double.POSITIVE_INFINITY
        }
        if (hovered === target) {
            hovered = null
            capture = null
        }
        if (focused === target) {
            focused = null
            textFocus?.invoke(false)
        }
    }

    /**
     * Cancels input before ownership passes to a native screen or another application.
     */
    fun reset() {
        val current = hovered
        val editor = focused
        hovered = null
        focused = null
        capture = null
        nearest = null
        distance = Double.POSITIVE_INFINITY
        textFocus?.invoke(false)
        current?.reset()
        if (editor !== current) editor?.reset()
    }

    private fun available(): Boolean {
        val client = Minecraft.getInstance()
        val ready = client.isWindowActive && client.level != null && FabricMinecraftScreenAccess.currentScreen(client) == null && FabricMinecraftScreenAccess.hasOverlay(client).not()
        if (ready.not() && (hovered != null || focused != null)) reset()
        return ready
    }
}

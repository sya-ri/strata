@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.runtime.spi.RuntimeTextInputFocus
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import net.minecraft.client.Minecraft

/**
 * One client-thread crosshair shared by the world pass and native input callbacks.
 * The last submitted frame owns the hit until another frame, focus loss or retirement.
 */
internal object WorldInput {
    private var nearest: WorldTarget? = null
    private var overlay = false
    private var priorityDepth = Double.POSITIVE_INFINITY
    private var hovered: WorldTarget? = null
    private var focused: WorldTarget? = null
    private val presses = linkedMapOf<PointerButton, Boolean>()
    val hasFocus: Boolean get() = focused != null
    var textFocus: ((RuntimeTextInputFocus?) -> Unit)? = null

    /**
     * A focused editor or captured target still needs the latest layout outside the field of view.
     */
    fun isFocused(target: WorldTarget?): Boolean = target != null && focused === target

    /**
     * Ordinary panels compete at the ray intersection. Overlays ignore the depth buffer, so the
     * last painted center wins even where tilted planes cross. Both passes break ties in opening order.
     */
    fun consider(
        target: WorldTarget,
        ray: WorldRay,
        quad: WorldQuad,
    ) {
        if (hovered !== target && presses.containsValue(true)) return
        val distance = target.project(ray, quad) ?: return
        val depth = if (quad.seeThrough) quad.depth.toDouble() else distance
        val takesPriority = if (quad.seeThrough == overlay) depth <= priorityDepth else quad.seeThrough
        if (nearest == null || takesPriority) {
            priorityDepth = depth
            overlay = quad.seeThrough
            nearest = target
        }
    }

    /**
     * Delivers motion after all panels have committed layout, so callbacks can safely mutate the registry.
     * If terrain blocks the closest ordinary hit it also blocks every farther hit on this ray.
     */
    fun finishFrame(ray: WorldRay?) {
        if (nearest == null && hovered == null && focused == null) return
        val captured = if (presses.isEmpty()) null else presses.entries.firstOrNull { it.value }?.key
        val candidate = nearest
        val depth = priorityDepth
        nearest = null
        priorityDepth = Double.POSITIVE_INFINITY
        if (available().not()) return
        val hit = candidate?.takeIf { overlay || it.unobstructed(checkNotNull(ray), depth) }
        val next = if (captured == null) hit else hovered
        if (hovered !== next) {
            presses.clear()
            hovered?.leave()
            hovered = next?.takeIf { it.active && available() }
        }
        hovered?.move(if (presses.isEmpty()) null else captured ?: presses.keys.first())
        textFocus?.invoke(focused?.textFocus)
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
        val consumed = presses.remove(button) ?: return false
        hovered?.let { it.pointer(PointerEvent.Release(it.position, button)) }
        // An ignored press reached vanilla. Its release must clear the native binding even if the UI handles it.
        return consumed
    }

    private fun press(button: PointerButton): Boolean {
        presses[button]?.let { return it }
        val target = hovered
        if (focused !== target) {
            focused?.reset()
            focused = null
            textFocus?.invoke(null)
        }
        if (target == null || target.inside.not()) return false
        // Text fields place the caret and acquire focus while allowing the press to bubble.
        val consumed = target.pointer(PointerEvent.Press(target.position, button)) || (button == PointerButton.Primary && target.editing)
        if (target.active && available() && hovered === target) {
            presses[button] = consumed
            if (consumed) focused = target
        }
        textFocus?.invoke(focused?.textFocus)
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
        textFocus?.invoke(focused?.textFocus)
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
            priorityDepth = Double.POSITIVE_INFINITY
        }
        if (hovered === target) {
            hovered = null
            presses.clear()
        }
        if (focused === target) {
            focused = null
            textFocus?.invoke(null)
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
        presses.clear()
        nearest = null
        priorityDepth = Double.POSITIVE_INFINITY
        textFocus?.invoke(null)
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

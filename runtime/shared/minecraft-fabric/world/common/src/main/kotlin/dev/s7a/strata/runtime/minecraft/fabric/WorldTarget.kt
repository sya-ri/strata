@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.runtime.minecraft.MinecraftUiHost
import dev.s7a.strata.runtime.spi.RuntimeTextInputFocus
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import net.minecraft.client.Minecraft
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import org.slf4j.LoggerFactory

/**
 * Client-thread input for one interactive panel. Never retains a level, a frame or a camera.
 */
internal class WorldTarget(
    private val host: MinecraftUiHost,
    private val viewport: IntSize,
    private val range: Double,
    private val fail: () -> Unit,
) {
    private val outside = IntOffset(-1, -1)
    private var previous: IntOffset? = null
    private var dispatching = false
    private var resetPending = false
    var position = outside
        private set
    val inside: Boolean get() = position.x in 0 until viewport.width && position.y in 0 until viewport.height
    var active = true
        private set
    var changed = false
    val textFocus: RuntimeTextInputFocus? get() = if (active) host.textInputFocus else null
    val editing: Boolean get() = textFocus != null

    /**
     * Keeps off-panel coordinates for captured drags, but never admits a press outside the viewport.
     */
    fun project(
        ray: WorldRay,
        quad: WorldQuad,
    ): Double? {
        val hit = ray.intersect(quad.transform, viewport, range)
        position = hit?.position ?: outside
        return hit?.takeIf { it.inside }?.distance
    }

    /**
     * Checks the one selected depth-tested plane and moves a blocked capture outside its viewport.
     */
    fun unobstructed(
        ray: WorldRay,
        distance: Double,
    ): Boolean {
        val client = Minecraft.getInstance()
        val entity = client.cameraEntity ?: return false
        val level = client.level ?: return false
        val clip = ClipContext(ray.origin, ray.point(distance), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity)
        if (level.clip(clip).type == HitResult.Type.MISS) return true
        position = outside
        return false
    }

    /**
     * Synthesizes motion for camera, entity and panel movement, including hover after a layout change.
     */
    fun move(button: PointerButton?) {
        val from = previous
        if (from == position && changed.not()) return
        previous = position
        changed = false
        pointer(PointerEvent.Move(position))
        if (previous == null) return
        if (button != null && from != null && from != position) {
            pointer(PointerEvent.Drag(position, button, position.x.toDouble() - from.x, position.y.toDouble() - from.y))
        }
    }

    /**
     * Aiming away ends hover but preserves keyboard focus until the next press or cancellation.
     */
    fun leave() {
        previous = null
        pointer(PointerEvent.Move(outside))
    }

    /**
     * Forwards a logical event to the same retained tree that painted the panel.
     */
    fun pointer(event: PointerEvent): Boolean = dispatch { dispatchPointer(event) }

    /**
     * Isolates a failed listener just like a failed world frame. Closing from a listener is deferred until frame end.
     */
    fun dispatch(operation: MinecraftUiHost.() -> InputResult): Boolean {
        if (active.not()) return false
        dispatching = true
        val result = runCatching { host.operation() }
        dispatching = false
        val consumed =
            result.getOrElse { failure ->
                fail()
                if ((failure is Exception).not()) throw failure
                LoggerFactory.getLogger(WorldTarget::class.java).warn("Strata closed a world display after input failed", failure)
                return true
            }
        if (resetPending) reset()
        return consumed == InputResult.Consumed
    }

    /**
     * Clears the retained capture and keyboard focus at a native input boundary.
     */
    fun reset() {
        previous = null
        // A listener can open a native screen. Its init hook must not re-enter the current host call.
        resetPending = dispatching
        if (resetPending) return
        dispatch {
            resetInputState()
            InputResult.Ignored
        }
    }

    /**
     * Invalidates outstanding native references before the registry releases the host.
     */
    fun retire() {
        active = false
        WorldInput.remove(this)
    }
}

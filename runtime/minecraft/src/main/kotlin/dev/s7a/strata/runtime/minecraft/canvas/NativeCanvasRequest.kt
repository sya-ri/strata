package dev.s7a.strata.runtime.minecraft.canvas

import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.render.PlatformDrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Immutable paint-cache identifier for one native canvas attachment.
 *
 * It contains no native handle, source, callback, node, host, or device reference.
 * Only its matching live native device may resolve it during final native preparation.
 * Retaining it after detachment does not extend any resource lifetime; resolution then fails before output.
 */
@InternalStrataRuntimeApi
public class NativeCanvasRequest internal constructor(
    internal val deviceId: Long,
    internal val attachmentId: Long,
) : PlatformDrawCommand {
    /**
     * Preparation derives its target from the final integral destination.
     * A fractional edge would stretch the canvas into the enclosing cell, so that request stays transparent.
     */
    override fun transformed(
        source: IntRect,
        destination: FloatRect,
    ): PlatformDrawCommand? {
        val horizontal = integralAxis(destination.left, destination.right)
        val vertical = integralAxis(destination.top, destination.bottom)
        return if (horizontal && vertical) this else null
    }

    private fun integralAxis(
        start: Float,
        end: Float,
    ): Boolean =
        start.toInt().toDouble() == start.toDouble() &&
            end.toInt().toDouble() == end.toDouble() &&
            end.toDouble() - start <= Int.MAX_VALUE
}

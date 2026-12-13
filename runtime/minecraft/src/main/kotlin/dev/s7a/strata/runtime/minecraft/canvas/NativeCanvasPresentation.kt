package dev.s7a.strata.runtime.minecraft.canvas

import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Detached read-only result of final native canvas preparation for one GUI batch.
 *
 * The original runtime frame is never changed.
 * This object retains only immutable commands, tokens, and optional CPU snapshots, never native storage or a producer.
 * An uncommitted Canvas remains transparent in the native display list, but immutable readiness metadata prevents an incomplete portable capture.
 * Read access and portable capture are safe from any thread; native submission and consumption remain device-thread operations.
 * Retaining this object cannot keep a native target alive after its device has retired the generation.
 * The internal constructor takes completed detached lists with no mutable construction alias; callers relinquish all mutation rights.
 * General caller-owned command lists enter through [NativeCanvasDevice.prepare], which first maps their membership into fresh storage.
 *
 * @param ownedCommands completed display-list membership transferred without another copy.
 * @param ownedSnapshots completed immutable capture receipts transferred without another copy.
 */
@InternalStrataRuntimeApi
public class NativeCanvasPresentation internal constructor(
    internal val deviceId: Long,
    internal val batchId: Long,
    ownedCommands: List<DrawCommand>,
    ownedSnapshots: List<NativeCanvasSnapshot>,
    private val hasUncommittedCanvases: Boolean = false,
) {
    /**
     * Read-only display-list snapshot in the exact original portable/native and clip order, with uncommitted Canvas requests omitted as transparent.
     */
    public val drawCommands: List<DrawCommand> = ownedCommands

    private val snapshots = ownedSnapshots

    /**
     * Creates a portable command list using only this presentation's matching immutable capture receipts.
     *
     * The entire list is validated before a result is returned.
     * Uncommitted Canvas requests, missing snapshots, mismatched extents or generations, and other platform commands fail explicitly.
     * This method never resolves a live token, performs readback, or invents replacement pixels.
     * Native snapshots become output-pixel image commands so rendering at the presentation's GUI scale preserves every physical texel.
     *
     * @return a detached read-only portable list preserving drawing order, destinations, and clips.
     * @throws IllegalStateException when any requested Canvas lacks a committed generation or any platform command lacks an exact matching snapshot.
     */
    public fun capture(): List<DrawCommand> = checkNotNull(captureOrNull()) { "Portable capture requires complete matching canvas snapshots for the submitted frame." }

    /**
     * Returns a complete portable capture, or null if a request is pending or an exact snapshot is unavailable.
     * Neither a partial list nor a substitution from another frame can escape this check.
     */
    public fun captureOrNull(): List<DrawCommand>? {
        if (hasUncommittedCanvases) return null
        return drawCommands.map { command ->
            if (command !is DrawCommand.Platform) return@map command
            val token = command.command as? NativeCanvasToken ?: return null
            if (token.deviceId != deviceId) return null
            val receipt = snapshots.singleOrNull { it.token === token } ?: return null
            if (receipt.image.size != token.physicalSize) return null
            DrawCommand.BlitImagePixels(
                receipt.image,
                IntRect(0, 0, token.physicalSize.width, token.physicalSize.height),
                command.bounds,
            )
        }
    }
}

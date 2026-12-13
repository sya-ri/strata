package dev.s7a.strata.render

import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Immutable opaque draw payload shared only between a platform element and its matching runtime adapter.
 *
 * Core retains the payload by reference and preserves its position in the ordered display list without inspecting it.
 * Implementations must be immutable snapshots that are safe to retain after the originating paint callback returns.
 * A backend must preflight foreign payloads and either reject the complete output or omit unsupported payloads before submission.
 */
@InternalStrataRuntimeApi
public interface PlatformDrawCommand {
    /**
     * Returns a presentation snapshot that cannot acquire native input or focus.
     * Drawing-only backends can retain the default; native widgets must disable their event surfaces.
     */
    public fun withoutInput(): PlatformDrawCommand = this

    /**
     * Optionally returns an immutable payload for fractional placement or scale.
     * Source contains the original local bounds; destination preserves exact transformed edges.
     * Core passes the result to the same backend inside enclosing integer bounds without interpreting it.
     * Null leaves this command transparent while preserving surrounding portable commands and clips.
     */
    public fun transformed(
        source: IntRect,
        destination: FloatRect,
    ): PlatformDrawCommand? = null
}

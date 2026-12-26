package dev.s7a.strata.runtime.web

import org.w3c.dom.HTMLElement
import kotlin.js.JsName

/**
 * Tracks exclusive host ownership without keeping abandoned DOM trees alive.
 */
@JsName("WeakSet")
internal external class MountedRoots {
    /**
     * Tests whether a host already owns this root.
     */
    fun has(root: HTMLElement): Boolean

    /**
     * Marks the root as mounted.
     */
    fun add(root: HTMLElement)

    /**
     * Releases the root for another mount.
     */
    fun delete(root: HTMLElement)
}

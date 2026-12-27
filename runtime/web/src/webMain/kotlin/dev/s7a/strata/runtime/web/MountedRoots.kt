package dev.s7a.strata.runtime.web

import org.w3c.dom.HTMLElement
import kotlin.js.JsAny

/**
 * Tracks exclusive host ownership without keeping abandoned DOM trees alive.
 */
internal external interface MountedRoots : JsAny {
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

/**
 * Independently loaded JS and Wasm bundles in one window must agree on ownership before transferring a definition.
 * Share only weak membership under a stable symbol. The registry holds no Kotlin objects or callbacks.
 */
internal fun pageMountedRoots(): MountedRoots =
    js(
        """(function () {
            var key = Symbol.for("dev.s7a.strata.runtime.web.mountedRoots");
            if (window[key] === undefined) {
                Object.defineProperty(window, key, { value: new WeakSet() });
            }
            return window[key];
        })()""",
    )

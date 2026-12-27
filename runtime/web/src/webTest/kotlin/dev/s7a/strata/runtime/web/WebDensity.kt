package dev.s7a.strata.runtime.web

import kotlin.js.JsAny

/**
 * Overrides the device scale for a synchronous paint and restores the original property on failure.
 */
internal fun withDensity(
    density: Int,
    action: () -> Unit,
) {
    val original = densityDescriptor()
    try {
        overrideDensity(density)
        action()
    } finally {
        restoreDensity(original)
    }
}

private fun densityDescriptor(): JsAny? = js("Object.getOwnPropertyDescriptor(window, 'devicePixelRatio') || null")

private fun overrideDensity(density: Int): Unit = js("Object.defineProperty(window, 'devicePixelRatio', { configurable: true, value: density })")

private fun restoreDensity(original: JsAny?): Unit = js("original ? Object.defineProperty(window, 'devicePixelRatio', original) : Reflect.deleteProperty(window, 'devicePixelRatio')")

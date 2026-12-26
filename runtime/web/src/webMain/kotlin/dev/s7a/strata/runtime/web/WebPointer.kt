package dev.s7a.strata.runtime.web

import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

/**
 * Mouse events without pointer metadata have no capture identity.
 */
internal fun pointerId(event: Event): Int? = js("Number.isInteger(event.pointerId) ? event.pointerId : null")

/**
 * Decodes the browser's pointer type at the event boundary.
 */
internal fun isTouch(event: Event): Boolean = js("event.pointerType === 'touch'")

/**
 * Requests delivery of subsequent pointer events to the host.
 */
internal fun capture(
    root: HTMLElement,
    id: Int,
): Unit = js("root.setPointerCapture(id)")

/**
 * Tests whether the host still owns capture.
 */
internal fun hasCapture(
    root: HTMLElement,
    id: Int,
): Boolean = js("root.hasPointerCapture(id)")

/**
 * Releases a captured pointer before host cleanup.
 */
internal fun releaseCapture(
    root: HTMLElement,
    id: Int,
): Unit = js("root.releasePointerCapture(id)")

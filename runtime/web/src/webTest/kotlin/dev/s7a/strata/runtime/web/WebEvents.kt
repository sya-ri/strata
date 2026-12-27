package dev.s7a.strata.runtime.web

import org.w3c.dom.events.Event

/**
 * Creates an editor event that reaches the delegated host listener.
 */
internal fun bubblingEvent(type: String): Event = js("new Event(type, { bubbles: true })")

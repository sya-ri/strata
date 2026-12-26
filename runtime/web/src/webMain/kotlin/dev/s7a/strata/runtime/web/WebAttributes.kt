package dev.s7a.strata.runtime.web

import org.w3c.dom.HTMLElement

/**
 * Synchronizes one owned attribute with the current DOM, including any adopted markup.
 * A null value removes stale state. Unchanged values produce no attribute mutations.
 */
internal fun HTMLElement.syncAttribute(
    name: String,
    value: String?,
) {
    if (getAttribute(name) == value) return
    if (value == null) removeAttribute(name) else setAttribute(name, value)
}

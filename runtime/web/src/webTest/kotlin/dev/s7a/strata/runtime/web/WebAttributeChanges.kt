package dev.s7a.strata.runtime.web

import org.w3c.dom.HTMLElement
import org.w3c.dom.MutationObserver
import org.w3c.dom.MutationObserverInit

/**
 * Counts synchronous DOM attribute changes in this subtree, excluding engine-specific CSSOM writes.
 */
internal fun HTMLElement.countAttributeChanges(action: () -> Unit): Int {
    val observer = MutationObserver { _, _ -> }
    try {
        observer.observe(this, attributeOptions())
        action()
        return nonStyleMutations(observer)
    } finally {
        observer.disconnect()
    }
}

/**
 * Detects transient inline styles as well as final changes on one element.
 * Ignore engines that report assignments without a change to the serialized style.
 */
internal fun HTMLElement.changesInlineStyle(action: () -> Unit): Boolean {
    val original = getAttribute("style")
    val observer = MutationObserver { _, _ -> }
    try {
        observer.observe(this, styleOptions())
        action()
        return original != getAttribute("style") || hadTransientStyle(observer, original)
    } finally {
        observer.disconnect()
    }
}

private fun styleOptions(): MutationObserverInit = js("({attributes: true, attributeFilter: ['style'], attributeOldValue: true})")

private fun hadTransientStyle(
    observer: MutationObserver,
    original: String?,
): Boolean = js("observer.takeRecords().some(function(record) { return record.oldValue !== original })")

// The generated initializer supplies a null attributeFilter, which browsers reject instead of treating as absent.
private fun attributeOptions(): MutationObserverInit = js("({attributes: true, subtree: true})")

private fun nonStyleMutations(observer: MutationObserver): Int = js("observer.takeRecords().filter(function(record) { return record.attributeName !== 'style' }).length")

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Checks ownership of a caller-supplied browser root through admission, failure and reuse.
 */
internal class WebRootOwnershipTest {
    @Test
    @Suppress("DEPRECATION")
    fun aSecondHostCannotAdoptOrRemoveTheCurrentScreen() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(90, 30)
        val waiting = UiDefinition { Text("Shared") }
        val legacy = ScreenDefinition("Fallback") { Text("Legacy") }
        mountWeb(UiDefinition { Text("Shared") }, root, viewport).use { first ->
            val child = root.firstElementChild
            val other = mountWebOrNull(waiting, root, viewport)
            other?.close()
            assertNull(other)
            assertFailsWith<IllegalStateException> { mountWeb(waiting, root, viewport) }
            assertFailsWith<IllegalStateException> { mountWeb(legacy, root, viewport) }
            first.render(IntSize(110, 40))
            assertSame(child, root.firstElementChild)
            assertEquals("Shared", root.textContent)
        }
        mountWeb(waiting, root, viewport).use { assertEquals("Shared", root.textContent) }
        mountWeb(legacy, root, viewport).use { assertEquals("Legacy", root.textContent) }
    }

    @Test
    fun independentBundlesShareOnlyLiveRootOwnership() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(90, 30)
        val other = pageMountedRoots()
        val waiting = UiDefinition { Text("Waiting") }
        val initial = root.outerHTML
        other.add(root)
        try {
            assertNull(mountWebOrNull(waiting, root, viewport))
            assertEquals(initial, root.outerHTML)
        } finally {
            other.delete(root)
        }

        mountWeb(waiting, root, viewport).use {
            assertTrue(other.has(root))
            assertFalse(other.has(root.cloneNode(true) as HTMLElement))
            assertEquals("Waiting", root.textContent)
        }
        assertFalse(other.has(root))
        assertEquals(initial, root.outerHTML)
    }

    @Test
    fun windowFocusOnlyRestoresTheScreenThatContainsTheActiveControl() {
        val viewport = IntSize(90, 30)
        val roots = List(2) { document.createElement("div") as HTMLElement }
        roots.forEach { document.body?.appendChild(it) }
        val hosts = roots.map { mountWeb(UiDefinition { Button("Button", modifier = Modifier.onActivate {}) }, it, viewport) }
        try {
            val buttons = roots.map { it.querySelector("button") as HTMLElement }
            val identity = checkNotNull(buttons[0].getAttribute("data-strata-owner"))
            assertEquals(identity, buttons[1].getAttribute("data-strata-owner"))
            for (button in buttons) {
                button.focus()
                assertSame(button, document.activeElement)
                window.dispatchEvent(Event("focus"))
                assertSame(button, document.activeElement)
            }
        } finally {
            hosts.forEach(WebUiHost::close)
            roots.forEach { it.remove() }
        }
    }

    @Test
    fun closingAfterResizeRestoresBorrowedStylesWithoutReplacingUnrelatedChanges() {
        val root = document.createElement("div") as HTMLElement
        root.tabIndex = 3
        root.style.position = "absolute"
        root.style.setProperty("width", "40%", "important")
        root.style.setProperty("touch-action", "pan-y", "important")
        val host = mountWeb(UiDefinition { Text("Owner") }, root, IntSize(90, 30))
        host.render(IntSize(110, 40))
        root.style.color = "green"
        host.close()
        assertEquals("absolute", root.style.position)
        assertEquals("40%", root.style.width)
        assertEquals("important", root.style.getPropertyPriority("width"))
        assertEquals("", root.style.height)
        assertEquals("pan-y", root.style.getPropertyValue("touch-action"))
        assertEquals("important", root.style.getPropertyPriority("touch-action"))
        assertEquals("green", root.style.color)
        assertEquals(3, root.tabIndex)
    }

    @Test
    fun failingSourceCleanupReleasesTheRootOnceBeforePropagating() {
        val root = document.createElement("div") as HTMLElement
        val failure = IllegalStateException("release")
        var releases = 0
        val source =
            StateSource {
                StateSubscription(StateSnapshot(StateRevision(0), "Live")) {
                    releases++
                    throw failure
                }
            }
        val viewport = IntSize(90, 30)
        val host = mountWeb(UiDefinition { Text(source) }, root, viewport)
        assertSame(failure, assertFailsWith<IllegalStateException> { host.close() })
        host.close()
        assertEquals(1, releases)
        assertNull(root.firstChild)
        assertNull(root.getAttribute("style"), root.outerHTML)
        mountWeb(UiDefinition { Text("Next") }, root, viewport).close()
    }

    @Test
    fun failedAdoptionLeavesTheOriginalRootAttributesAndReleasesItForRetry() {
        val root = document.createElement("div") as HTMLElement
        root.style.setProperty("touch-action", "pan-y", "important")
        root.textContent = "Pending"
        val initial = root.outerHTML
        val viewport = IntSize(30, 10)
        assertNull(mountWebOrNull(UiDefinition { Text("New") }, root, viewport))
        assertEquals(initial, root.outerHTML)
        root.textContent = ""
        mountWeb(UiDefinition { Text("New") }, root, viewport).close()
    }
}

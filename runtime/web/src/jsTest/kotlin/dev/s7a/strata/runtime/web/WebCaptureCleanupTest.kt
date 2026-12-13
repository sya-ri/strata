package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onCapturedPointerEvent
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Exercises native reset listeners in a browser with a live captured gesture.
 */
internal class WebCaptureCleanupTest {
    @Test
    fun blurAndPointerCancellationClearObservedDragStateOnce() {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val dragging = mutableStateOf(false)
        var cancellations = 0
        val definition =
            UiDefinition {
                dragging.value
                Spacer(
                    Modifier.onCapturedPointerEvent(onCancel = {
                        cancellations++
                        dragging.value = false
                    }) { _, _ ->
                        dragging.value = true
                        InputResult.Consumed
                    },
                )
            }
        val size = IntSize(100, 60)
        val host = mountWeb(definition, root, size)
        try {
            fun start() {
                val bounds = root.getBoundingClientRect()
                val init = MouseEventInit(clientX = bounds.left.toInt() + 4, clientY = bounds.top.toInt() + 4, cancelable = true)
                root.dispatchEvent(MouseEvent("pointerdown", init))
                assertTrue(dragging.value)
            }
            start()
            window.dispatchEvent(Event("blur"))
            assertFalse(dragging.value)
            start()
            root.dispatchEvent(Event("pointercancel"))
            root.dispatchEvent(Event("lostpointercapture"))
            assertFalse(dragging.value)
            assertEquals(2, cancellations)
            host.render(size)
        } finally {
            host.close()
            root.remove()
        }
    }
}

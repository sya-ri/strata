package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.size
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Covers geometry and native movement of two scrollable DOM views of one document.
 */
internal class WebEditorScrollTest {
    @Test
    fun nativeRoundingAndDelayedScrollEventsCannotMoveTheSharedPosition() {
        val state = TextAreaState("line\n".repeat(22))
        state.scrollState.scrollTo(140.375)
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val viewport = IntSize(180, 210)
        val host =
            mountWeb(
                UiDefinition {
                    Column {
                        TextArea(state, TextAreaViewport.Size(IntSize(160, 150)))
                        TextArea(state, TextAreaViewport.Size(IntSize(160, 38)))
                    }
                },
                root,
                viewport,
            )
        try {
            val shortRange = root.querySelector("textarea") as HTMLTextAreaElement
            val longRange = root.querySelectorAll("textarea").item(1) as HTMLTextAreaElement
            assertTrue(shortRange.scrollTop < longRange.scrollTop)
            assertEquals(140.375, state.scrollState.metrics.offset)
            for (area in listOf(shortRange, longRange)) area.dispatchEvent(Event("scroll"))
            assertEquals(140.375, state.scrollState.metrics.offset)
            shortRange.scrollTop = 30.0
            shortRange.dispatchEvent(Event("scroll"))
            assertEquals(30.0, state.scrollState.metrics.offset)
            assertEquals(30.0, longRange.scrollTop)
            state.scrollState.scrollBy(0.25)
            host.render(viewport)
            longRange.dispatchEvent(Event("scroll"))
            assertEquals(30.25, state.scrollState.metrics.offset)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun connectingAPreparedRootPublishesGeometryWithoutAnotherApplicationUpdate() {
        val state = TextAreaState("line\n".repeat(20))
        state.scrollState.scrollTo(49.0)
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(150, 60)
        val host = mountWeb(UiDefinition { TextArea(state, TextAreaViewport.Lines(150, 3)) }, root, viewport)
        try {
            assertEquals(0, state.scrollState.metrics.contentExtent)
            checkNotNull(document.body).appendChild(root)
            host.render(viewport)
            assertTrue(state.scrollState.metrics.canScroll)
            assertEquals(49.0, (root.querySelector("textarea") as HTMLTextAreaElement).scrollTop)
            root.remove()
            host.render(viewport)
            assertEquals(0, state.scrollState.metrics.contentExtent)
            assertEquals(49.0, state.scrollState.metrics.offset)
        } finally {
            host.close()
            root.remove()
        }
    }

    @Test
    fun collapsingAnEditorReleasesItsNativeGeometryAndRestoresItsPositionWhenVisible() {
        val state = TextAreaState("line\n".repeat(20))
        val height = mutableStateOf(50)
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        val viewport = IntSize(160, 70)
        val host = mountWeb(UiDefinition { Column { TextArea(state, TextAreaViewport.Size(IntSize(160, 50)), modifier = Modifier.size(160, height.value)) } }, root, viewport)
        try {
            assertTrue(state.scrollState.metrics.canScroll)
            state.scrollState.scrollTo(42.0)
            height.value = 0
            host.render(viewport)
            assertEquals(0, root.querySelectorAll("textarea").length)
            assertEquals(0, state.scrollState.metrics.contentExtent)
            assertEquals(42.0, state.scrollState.metrics.offset)
            height.value = 50
            host.render(viewport)
            assertEquals(42.0, (root.querySelector("textarea") as HTMLTextAreaElement).scrollTop)
        } finally {
            host.close()
            root.remove()
        }
    }
}

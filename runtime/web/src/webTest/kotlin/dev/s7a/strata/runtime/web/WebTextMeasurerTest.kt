package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextWrap
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Checks measurement work and lifetime independently of browser timing.
 */
internal class WebTextMeasurerTest {
    private val viewport = IntSize(400, 200)

    @Test
    fun fixedWidthButtonsDoNotAllocateAMeasurementCanvas() {
        CanvasEncodingProbe().use { probe ->
            val root = document.createElement("div") as HTMLElement
            val definition =
                UiDefinition {
                    Column {
                        Button("Fixed", width = 80, modifier = Modifier.onActivate {})
                    }
                }
            mountWeb(definition, root, viewport).use {
                assertEquals("80px", (root.firstElementChild as HTMLElement).style.width)
                assertTrue(probe.canvases.isEmpty())
            }
        }
    }

    @Test
    fun singleAndMultilineTextShareOnlyTheCurrentHostsScratchSurface() {
        val root = document.createElement("div") as HTMLElement
        val other = document.createElement("div") as HTMLElement
        val label = mutableStateOf("i")

        fun screen() =
            UiDefinition {
                Column {
                    Text(label.value)
                    Text(label.value, layout = TextLayout.Multiline(TextWrap.None))
                }
            }

        CanvasEncodingProbe().use { probe ->
            mountWeb(screen(), root, viewport).use { host ->
                val surface = probe.canvases.single()
                val first = root.firstElementChild as HTMLElement
                val second = root.lastElementChild as HTMLElement
                val narrow = first.style.width
                repeat(4) {
                    label.value = "Wide text"
                    host.render(viewport)
                    assertTrue(first.style.width != narrow)
                    assertEquals(first.style.width, second.style.width)
                    label.value = "i"
                    host.render(viewport)
                    assertEquals(narrow, first.style.width)
                    assertEquals(narrow, second.style.width)
                }
                assertSame(surface, probe.canvases.single())
                mountWeb(screen(), other, viewport).use {
                    assertEquals(2, probe.canvases.size)
                    assertEquals(narrow, (other.firstElementChild as HTMLElement).style.width)
                }
                assertEquals(0, probe.canvases.last().width)
                assertEquals(1, surface.width)
                assertEquals(1, surface.height)
            }
            assertTrue(probe.canvases.all { it.width == 0 && it.height == 0 })
        }
    }

    @Test
    fun eachBorrowUsesTheRequestedFont() {
        val measurer = WebTextMeasurer()
        measurer.use {
            fun width(size: Int) = measurer.forFont("${size}px sans-serif").measureText("Strata").width
            val small = width(10)
            assertTrue(small < width(24))
            assertEquals(small, width(10))
        }
        assertFailsWith<IllegalStateException> { measurer.forFont("10px sans-serif") }
    }

    @Test
    fun initialCompositionFailureReleasesTheMeasurementSurface() {
        val root = document.createElement("div") as HTMLElement
        CanvasEncodingProbe().use { probe ->
            val failure = IllegalStateException("Failed after measuring text")
            val definition =
                UiDefinition {
                    Text("Before failure")
                    throw failure
                }
            assertSame(failure, assertFailsWith<IllegalStateException> { mountWeb(definition, root, viewport) })
            assertEquals(0, probe.canvases.single().width)
            assertEquals(0, probe.canvases.single().height)
        }
    }
}

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TextInputAppearance
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.web.CanvasEncodingProbe.FailurePoint
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Verifies editor frame encoding independently of retained text and native editor identity.
 */
internal class WebEditorFrameRenderingTest {
    @Test
    fun unavailableCustomFramesRestoreTheDefaultWithoutReplacingTheEditor() {
        val source = ImageSource.Pixels(createDrawImage(IntSize(3, 3), IntArray(9) { -1 }))
        val custom = TextInputAppearance.Custom(source, source, ArgbColor(-1))
        val current = mutableStateOf(custom)
        val field = TextFieldState("retained")
        val root = document.createElement("div") as HTMLElement
        val size = IntSize(160, 30)
        val host = mountWeb(UiDefinition { TextField(field, current.value, size) }, root, size)
        try {
            val input = root.querySelector("input") as HTMLInputElement
            assertTrue(input.style.getPropertyValue("border-image-source").startsWith("url("))
            val missing = ImageSource.Resource(ResourceId("test", "missing"))
            val empty = ImageSource.Pixels(createDrawImage(IntSize(1, 1), intArrayOf(-1)))
            val wide = ImageSource.Pixels(createDrawImage(IntSize(20_000, 3), IntArray(60_000)))
            for (frame in listOf(missing, empty, wide)) {
                current.value = custom.copy(focused = frame)
                host.render(size)
                assertSame(input, root.querySelector("input"))
                assertEquals("retained", input.value)
                assertEquals("", input.style.getPropertyValue("border-image-source"))
                assertEquals("1px", input.style.borderWidth)
                assertEquals("3px", input.style.padding)
                assertEquals("", input.style.backgroundColor)
            }
            current.value = custom
            host.render(size)
            assertTrue(input.style.getPropertyValue("border-image-source").startsWith("url("))
        } finally {
            host.close()
        }
    }

    @Test
    fun sharedFramePixelsAreEncodedOnceAcrossSiblingUpdatesAndResize() {
        val image = createDrawImage(IntSize(3, 3), IntArray(9) { 0xff224466.toInt() })
        val source = ImageSource.Pixels(image)
        val appearance = TextInputAppearance.Custom(source, source, ArgbColor(-1))
        val revision = mutableStateOf(0)
        val field = TextFieldState("retained")
        val area = TextAreaState("multiline")
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        CanvasEncodingProbe().use { probe ->
            val host =
                mountWeb(
                    UiDefinition {
                        Column {
                            Text("Revision ${revision.value}")
                            TextField(field, appearance, IntSize(160, 30), key = ElementKey("field"))
                            TextArea(area, appearance, TextAreaViewport.Size(IntSize(160, 30)), key = ElementKey("area"))
                        }
                    },
                    root,
                    IntSize(200, 100),
                )
            try {
                val input = root.querySelector("input") as HTMLInputElement
                val frame = input.style.getPropertyValue("border-image-source")
                assertEquals(1, probe.encodings)
                assertContentEquals(image.copyArgb(), probe.lastPixels)
                input.focus()
                input.setSelectionRange(1, 3)
                host.render(IntSize(200, 100))
                repeat(3) { index ->
                    assertFalse(
                        input.changesInlineStyle {
                            revision.value += 1
                            host.render(IntSize(220 + index, 100))
                        },
                    )
                    assertSame(input, root.querySelector("input"))
                    assertEquals(1, input.selectionStart)
                    assertEquals(3, input.selectionEnd)
                    assertEquals(frame, input.style.getPropertyValue("border-image-source"))
                }
                assertEquals(1, probe.encodings)
            } finally {
                host.close()
                root.remove()
            }
        }
    }

    @Test
    fun temporaryBitmapsAreReleasedAfterEachEncodingFailureStage() {
        val image = createDrawImage(IntSize(3, 3), IntArray(9) { 0xff224466.toInt() })
        for (stage in listOf(FailurePoint.Context, FailurePoint.Pixels, FailurePoint.Encode)) {
            CanvasEncodingProbe().use { probe ->
                probe.failurePoint = stage
                assertSame(probe.failure, assertFailsWith<IllegalStateException> { WebImageRasterizer.dataUrl(image) })
                assertEquals(0, probe.encodings)
                assertEquals(1, probe.canvases.size)
                assertEquals(0, probe.canvases.single().width)
                assertEquals(0, probe.canvases.single().height)
            }
        }
    }
}

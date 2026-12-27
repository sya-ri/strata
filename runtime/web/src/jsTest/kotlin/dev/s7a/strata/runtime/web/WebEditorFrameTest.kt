package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TextInputAppearance
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.web.CanvasEncodingProbe.FailurePoint
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Inspects the private JavaScript frame map to verify exact retention and release without a production probe.
 */
internal class WebEditorFrameTest {
    @Test
    fun onlyCurrentResolvedImageIdentitiesAreRetained() {
        val normal = createDrawImage(IntSize(3, 3), IntArray(9) { 0xff224466.toInt() })
        val focused = createDrawImage(IntSize(3, 3), IntArray(9) { 0xff668822.toInt() })
        val disabled = createDrawImage(IntSize(3, 3), IntArray(9) { 0xff886644.toInt() })
        val id = ResourceId("test", "editor")
        val appearance = TextInputAppearance.Custom(ImageSource.Resource(id), ImageSource.Pixels(focused), ArgbColor(-1), ImageSource.Pixels(disabled))
        val resources = WebUiResources(images = mapOf(id to normal))
        val element = document.createElement("input") as HTMLElement
        val editor = WebEditorPresentation(1, false, "retained", 100, true, false, TextStyle.TextField, appearance, "12px monospace", false, 0)
        CanvasEncodingProbe().use { probe ->
            WebEditorDom().use { dom ->
                val frames = frames(dom)

                fun render(current: WebEditorPresentation) {
                    dom.beginFrame()
                    dom.update(element, current, resources)
                    dom.endFrame()
                }
                render(editor)
                assertEquals(1, probe.encodings)
                assertTrue(frames.has(normal) as Boolean)
                render(editor.copy(focused = true))
                assertEquals(2, probe.encodings)
                assertContentEquals(focused.copyArgb(), probe.lastPixels)
                assertTrue(frames.has(focused) as Boolean)
                assertFalse(frames.has(normal) as Boolean)
                render(editor.copy(focused = true, enabled = false))
                assertEquals(3, probe.encodings)
                assertContentEquals(disabled.copyArgb(), probe.lastPixels)
                assertTrue(frames.has(disabled) as Boolean)
                assertFalse(frames.has(focused) as Boolean)
                val equalPixels = createDrawImage(normal.size, normal.copyArgb())
                assertEquals(normal, equalPixels)
                assertNotSame(normal, equalPixels)
                val equalAppearance = appearance.copy(normal = ImageSource.Pixels(equalPixels))
                render(editor.copy(appearance = equalAppearance))
                render(editor)
                assertEquals(5, probe.encodings)
                repeat(32) { index ->
                    val replacement = createDrawImage(normal.size, IntArray(9) { 0xff000000.toInt() or index })
                    render(editor.copy(appearance = appearance.copy(normal = ImageSource.Pixels(replacement))))
                    assertEquals(1, frames.size as Int)
                    assertTrue(frames.has(replacement) as Boolean)
                    assertFalse(frames.has(normal) as Boolean)
                }
                render(editor.copy(appearance = TextInputAppearance.Default))
                assertEquals(0, frames.size as Int)
                assertEquals("", element.style.getPropertyValue("border-image-source"))
                val second = document.createElement("textarea") as HTMLElement
                dom.beginFrame()
                dom.update(element, editor, resources)
                dom.update(second, editor.copy(identity = 2, multiline = true, focused = true), resources)
                dom.endFrame()
                assertEquals(2, frames.size as Int)
                assertTrue(frames.has(normal) as Boolean)
                assertTrue(frames.has(focused) as Boolean)
                dom.beginFrame()
                dom.endFrame()
                assertEquals(0, frames.size as Int)
                render(editor)
                dom.close()
                assertEquals(0, frames.size as Int)
            }
        }
    }

    @Test
    fun hostsReleaseIndependentFramesOnCloseAndFailedEncoding() {
        val image = createDrawImage(IntSize(3, 3), IntArray(9) { 0xff224466.toInt() })
        val source = ImageSource.Pixels(image)
        val appearance = mutableStateOf(TextInputAppearance.Custom(source, source, ArgbColor(-1)))
        val firstRoot = document.createElement("div") as HTMLElement
        val secondRoot = document.createElement("div") as HTMLElement
        CanvasEncodingProbe().use { probe ->
            val firstState = TextFieldState("first")
            val secondState = TextFieldState("second")
            val first = mountWeb(UiDefinition { TextField(firstState, appearance.value, IntSize(160, 30)) }, firstRoot, IntSize(200, 40))
            val second = mountWeb(UiDefinition { TextField(secondState, appearance.value, IntSize(160, 30)) }, secondRoot, IntSize(200, 40))
            try {
                val firstFrames = frames(first)
                val secondFrames = frames(second)
                assertNotSame(firstFrames, secondFrames)
                assertEquals(2, probe.encodings)
                first.close()
                assertEquals(0, firstFrames.size as Int)
                assertEquals(1, secondFrames.size as Int)
                val replacement = createDrawImage(image.size, IntArray(9) { 0xff668822.toInt() })
                appearance.value = appearance.value.copy(normal = ImageSource.Pixels(replacement))
                probe.failurePoint = FailurePoint.Encode
                assertSame(probe.failure, assertFailsWith<IllegalStateException> { second.render(IntSize(200, 40)) })
                assertEquals(0, secondFrames.size as Int)
                assertEquals(0, secondRoot.childNodes.length)
                assertTrue(probe.canvases.all { it.width == 0 && it.height == 0 })
            } finally {
                first.close()
                second.close()
            }
        }
    }

    private fun frames(host: WebUiHost): dynamic {
        val renderer = js("Object.values")(host).unsafeCast<Array<Any?>>().filterIsInstance<WebDomRenderer>().single()
        val editors = js("Object.values")(renderer).unsafeCast<Array<Any?>>().filterIsInstance<WebEditorDom>().single()
        return frames(editors)
    }

    private fun frames(editors: WebEditorDom): dynamic = js("Object.values")(editors).unsafeCast<Array<Any>>().single { it.asDynamic().constructor === js("Map") }
}

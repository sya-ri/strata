package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextShadow
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextOverflow
import dev.s7a.strata.text.TextWrap
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.parsing.DOMParser
import kotlin.js.toJsString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Checks fonts, line heights and Minecraft-compatible text colors in initial, adopted, and updated DOM for both themes.
 */
internal class WebTextStyleTest {
    @Test
    @OptIn(InternalStrataRuntimeApi::class)
    fun retainedFontAndLineHeightCanChangeIndependently() {
        val root = document.createElement("div") as HTMLElement
        val size = IntSize(120, 40)
        val initial = WebPresentation(1, WebPresentation.Kind.Text, "Label", true, TextStyle.Normal)
        val label = mutableStateOf(initial)
        val session = createRuntimeUiSession { WebPrimitiveElement(label.value, size, { 1 }, Modifier, null) }
        val renderer = WebDomRenderer(root)

        fun render(presentation: WebPresentation): HTMLElement {
            label.value = presentation
            renderer.render(session.frame(Constraints.fixed(size.width, size.height)))
            return root.firstElementChild as HTMLElement
        }

        try {
            session.attach()
            val element = render(initial)
            val multiline = initial.copy(font = "18px monospace", lineHeight = 20, lineSpacing = 2)
            assertSame(element, render(multiline))
            assertEquals("18px", element.style.fontSize)
            assertEquals("monospace", element.style.fontFamily)
            assertEquals("22px", element.style.lineHeight)
            assertSame(element, render(multiline.copy(lineSpacing = 5)))
            assertEquals("25px", element.style.lineHeight)
            assertSame(element, render(multiline.copy(font = "20px serif")))
            assertEquals("20px", element.style.fontSize)
            assertEquals("22px", element.style.lineHeight)
            assertSame(element, render(initial))
            assertEquals("16px", element.style.fontSize)
            assertEquals("", element.style.lineHeight)
        } finally {
            renderer.close()
            session.close()
        }
        assertFalse(root.hasChildNodes())
    }

    @Test
    fun hydrationAppliesTheThemeFontOnceAndSiblingUpdatesPreserveInlineStyles() {
        val viewport = IntSize(240, 64)
        val title = mutableStateOf("First")

        fun definition(): UiDefinition =
            UiDefinition {
                Column {
                    Text(title.value)
                    Text("Stable")
                }
            }

        for (theme in WebTheme.entries) {
            val root = document.createElement("div") as HTMLElement
            root.innerHTML = renderWebHtml(definition(), viewport, theme)
            val label = root.lastElementChild as HTMLElement
            label.style.font = "italic 32px serif"
            mountWeb(definition(), root, viewport, theme).use { host ->
                assertSame(label, root.lastElementChild)
                assertEquals("16px", label.style.fontSize)
                assertEquals("normal", label.style.fontStyle)
                assertEquals("", label.style.lineHeight)
                assertFalse(
                    label.changesInlineStyle {
                        title.value += " updated"
                        host.render(viewport)
                    },
                )
                assertEquals(title.value, root.firstElementChild?.textContent)
            }
        }
    }

    @Test
    fun bothThemesRenderTheDeclaredStyleAndRetainTheAdoptedTextNode() {
        val viewport = IntSize(200, 100)
        for (theme in WebTheme.entries) {
            val style = mutableStateOf(TextStyle.Inactive.copy(shadow = null))

            fun definition(): UiDefinition = UiDefinition("Text styles") { Text("Guidance", style = style.value) }
            val root = document.createElement("div") as HTMLElement
            root.innerHTML = renderWebHtml(definition(), viewport, theme)
            val label = assertNotNull(root.firstElementChild) as HTMLElement
            assertEquals("rgb(160, 160, 160)", label.style.color)
            assertEquals("none", label.style.textShadow)
            assertNotNull(document.body).appendChild(root)
            try {
                mountWeb(definition(), root, viewport, theme).use { host ->
                    assertSame(label, root.firstElementChild)
                    assertEquals("rgb(41, 37, 34)", window.getComputedStyle(root).backgroundColor)
                    style.value = TextStyle(ArgbColor(0xff4080c0.toInt()), TextShadow.Color(ArgbColor(0xff206040.toInt())))
                    host.render(viewport)
                    assertSame(label, root.firstElementChild)
                    assertEquals("rgb(64, 128, 192)", label.style.color)
                    assertTrue(label.style.textShadow.contains("rgb(32, 96, 64)"))
                    assertTrue(label.style.textShadow.contains("1px 1px"))
                    style.value = TextStyle(ArgbColor(0x804080c0.toInt()))
                    host.render(viewport)
                    assertTrue(label.style.color.startsWith("rgba(64, 128, 192,"))
                    assertTrue(label.style.textShadow.contains("rgba(16, 32, 48,"))
                    style.value = style.value.copy(shadow = null)
                    host.render(viewport)
                    assertEquals("none", window.getComputedStyle(label).textShadow)
                }
            } finally {
                root.parentNode?.removeChild(root)
            }
        }
    }

    @Test
    fun tightTextClipsItsPixelsWithoutShorteningTheAccessibleLabel() {
        val viewport = IntSize(44, 12)
        val label = "A long label that extends outside the allocation"
        for (layout in listOf(TextLayout.SingleLine, TextLayout.Multiline(TextWrap.None))) {
            val root = document.createElement("div") as HTMLElement
            mountWeb(UiDefinition { Text(label, layout = layout) }, root, viewport).use {
                val element = assertNotNull(root.firstElementChild) as HTMLElement
                assertEquals(label, element.textContent)
                assertEquals("hidden", element.style.getPropertyValue("overflow"))
                assertEquals(label, element.getAttribute("aria-label"))
            }
        }
    }

    @Test
    fun horizontalEllipsisKeepsTheOriginalTextAndSurvivesHydrationAndResize() {
        val label = "AB🙂CDEFGHIJK"
        val layout = TextLayout.Multiline(TextWrap.None, overflow = TextOverflow.Ellipsis)

        fun definition() = UiDefinition { Text(label, layout = layout) }
        val viewport = IntSize(44, 30)
        val root = document.createElement("div") as HTMLElement
        root.innerHTML = renderWebHtml(definition(), viewport)
        val element = assertNotNull(root.firstElementChild) as HTMLElement
        val clipped = assertNotNull(element.textContent)
        assertTrue(clipped.endsWith("…"))
        assertTrue(label.startsWith(clipped.dropLast(1)))
        assertTrue(clipped.dropLast(1).lastOrNull()?.isHighSurrogate() != true)
        mountWeb(definition(), root, viewport).use { host ->
            assertSame(element, root.firstElementChild)
            assertEquals(label, element.getAttribute("aria-label"))
            host.render(IntSize(300, 30))
            assertEquals(label, element.textContent)
        }
    }

    @Test
    fun lineSpacingAddsSpaceOnlyBetweenLinesAndTheFirstLineStaysVisible() {
        val root = document.createElement("div") as HTMLElement
        val spacing = mutableStateOf(0)
        val viewport = IntSize(150, 100)
        val definition = UiDefinition { Text("First\nSecond", layout = TextLayout.Multiline(lineSpacing = spacing.value)) }
        assertNotNull(document.body).appendChild(root)
        try {
            mountWeb(definition, root, viewport).use { host ->
                val element = assertNotNull(root.firstElementChild) as HTMLElement

                fun firstGlyphY(): Double {
                    val text = assertNotNull(element.firstChild)
                    val range = document.createRange()
                    range.setStart(text, 0)
                    range.setEnd(text, 1)
                    return range.getBoundingClientRect().top - element.getBoundingClientRect().top
                }
                val baseline = firstGlyphY()
                spacing.value = 24
                host.render(viewport)
                assertEquals(baseline, firstGlyphY(), 1.0)
                spacing.value = Int.MAX_VALUE
                host.render(viewport)
                assertEquals("First", element.textContent)
                assertEquals(baseline, firstGlyphY(), 1.0)
            }
        } finally {
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun standaloneNativeDocumentIncludesTheDarkDefaultBackgroundBeforeStartup() {
        val html = renderWebDocument(UiDefinition("Native") { Text("White text") }, IntSize(200, 100), "Native", "app.js")
        val parsed = DOMParser().parseFromString(html, "text/html".toJsString())
        assertTrue(assertNotNull(parsed.head?.querySelector("style")).textContent.orEmpty().contains("#292522"))
        assertEquals("native", parsed.getElementById("strata-root")?.getAttribute("data-strata-theme-root"))
    }
}

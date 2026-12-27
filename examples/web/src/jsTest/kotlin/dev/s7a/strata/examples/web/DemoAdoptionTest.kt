package dev.s7a.strata.examples.web

import dev.s7a.strata.runtime.web.mountWeb
import dev.s7a.strata.runtime.web.renderWebHtml
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.parsing.DOMParser
import kotlin.js.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Checks that every compiled factory independently reproduces the initial retained tree.
 */
internal class DemoAdoptionTest {
    @Test
    fun everyDemoAdoptsIndependentlyRenderedInitialElements() {
        Demo.entries.forEach { demo ->
            val root = document.createElement("div") as HTMLElement
            val initial = renderWebHtml(demo.definition(), Demo.viewport)
            root.innerHTML = initial
            val children = (0 until root.children.length).map { root.children.item(it) }
            mountWeb(demo.definition(), root, Demo.viewport).use {
                assertEquals(children.size, root.children.length)
                children.forEachIndexed { index, child -> assertSame(child, root.children.item(index)) }
            }
            assertEquals(initial, renderWebHtml(demo.definition(), Demo.viewport))
        }
    }

    @Test
    fun documentGenerationIsRepeatableAndRejectsUnknownInputs() {
        assertEquals(DemoDocuments.render("master"), DemoDocuments.render("master"))
        assertFailsWith<IllegalArgumentException> { Demo.decode("missing") }
        assertFailsWith<IllegalArgumentException> { DemoDocuments.render("../unexpected") }
    }

    @Test
    fun demoNavigationMatchesThePublishedLayout() {
        listOf("master" to false, "v1.2.3" to true).forEach { (revision, snapshot) ->
            val pages = JSON.parse<Array<Json>>(DemoDocuments.render(revision))
            assertEquals(Demo.entries.size + 1, pages.size)
            pages.forEachIndexed { index, page ->
                val html = DOMParser().parseFromString(page["html"] as String, "text/html")
                val snapshotIndex = if (index == 0) "../index.html" else "../../index.html"
                val brand = html.querySelector("nav a.brand")?.getAttribute("href")
                val api = html.querySelector("nav a:last-child")?.getAttribute("href")
                assertEquals(if (snapshot) snapshotIndex else "/", brand)
                assertEquals(if (snapshot) snapshotIndex else "/api/", api)
            }
        }
    }

    @Test
    fun sourceLinksUseTheRequestedRevision() {
        val revision = "1234567890abcdef1234567890abcdef12345678"
        val documents = DemoDocuments.render(revision)
        Demo.entries.forEach { demo ->
            assertTrue(documents.contains("https://github.com/sya-ri/strata/blob/$revision/examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/${demo.sourceFile}"))
        }
    }
}

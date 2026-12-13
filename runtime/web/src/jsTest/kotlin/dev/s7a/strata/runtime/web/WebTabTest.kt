package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Tab
import dev.s7a.strata.component.TabSelectionIndicator
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Checks caller-owned selection, native accessibility activation and indicator layout.
 */
internal class WebTabTest {
    @Test
    fun selectionAndIndicatorsFollowTheCallerAcrossHydrationAndResize() {
        val root = document.createElement("div") as HTMLElement
        val viewport = IntSize(40, 24)
        val active = mutableStateOf(false)
        val custom = mutableStateOf(false)
        val bar =
            TabSelectionIndicator.Custom {
                Spacer(Modifier.size(20, 3).background(ArgbColor(0xFF0000FF.toInt())))
            }

        fun screen() =
            UiDefinition {
                Tab(
                    "Details",
                    selected = active.value,
                    indicator = if (custom.value) bar else TabSelectionIndicator.Underline,
                    modifier = Modifier.onActivate { active.value = active.value.not() },
                )
            }
        root.innerHTML = renderWebHtml(screen(), viewport)
        val tab = root.firstElementChild as HTMLButtonElement
        assertEquals("tab", tab.getAttribute("role"))
        assertEquals("false", tab.getAttribute("aria-selected"))
        active.value = true
        assertNull(mountWebOrNull(screen(), root, viewport))
        active.value = false
        mountWeb(screen(), root, viewport).use { host ->
            tab.click()
            host.render(viewport)
            assertSame(tab, root.firstElementChild)
            assertEquals("true", tab.getAttribute("aria-selected"))
            assertEquals("underline", tab.style.textDecoration)
            custom.value = true
            host.render(viewport)
            assertEquals("", tab.style.textDecoration)
            val indicator = root.lastElementChild as HTMLElement
            assertEquals("10px", indicator.style.left)
            assertEquals("21px", indicator.style.top)
            host.render(IntSize(5, 2))
            assertEquals("5px", indicator.style.width)
            assertEquals("2px", indicator.style.height)
            tab.click()
            host.render(viewport)
            assertEquals("false", tab.getAttribute("aria-selected"))
            assertEquals(1, root.childElementCount)
        }
    }
}

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Checkbox
import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.CycleButton
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.Slider
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onCheckedChange
import dev.s7a.strata.modifier.onCycle
import dev.s7a.strata.modifier.onSliderChange
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.KeyboardEventInit
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import org.w3c.dom.events.WheelEvent
import org.w3c.dom.events.WheelEventInit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Drives typed actions, native accessibility and capture through real browser events.
 */
internal class WebControlTest {
    private val viewport = IntSize(101, 32)

    @Test
    fun checkboxHydratesUpdatesPeersAndReleasesBothSubscriptions() =
        withRoot { root ->
            val size = IntSize(101, 64)
            val first = CheckboxState()
            val selected = mutableStateOf(first)
            val changes = mutableListOf<Boolean>()

            fun screen() =
                UiDefinition {
                    Column {
                        Checkbox("First", selected.value, modifier = Modifier.onCheckedChange { changes.add(it) })
                        Checkbox("Second", first, enabled = false)
                    }
                }
            root.innerHTML = renderWebHtml(screen(), size)
            val checkbox = root.firstElementChild as HTMLButtonElement
            val disabled = root.lastElementChild as HTMLButtonElement
            assertEquals("checkbox", checkbox.getAttribute("role"))
            first.checked = true
            assertNull(mountWebOrNull(screen(), root, size))
            first.checked = false
            mountWeb(screen(), root, size).use { host ->
                assertSame(checkbox, root.firstElementChild)
                checkbox.click()
                assertEquals(listOf(true), changes)
                assertEquals("true", checkbox.getAttribute("aria-checked"))
                assertEquals("true", disabled.getAttribute("aria-checked"))
                assertTrue(disabled.disabled)
                disabled.click()
                assertTrue(first.checked)
                selected.value = CheckboxState()
                host.render(size)
                assertEquals("false", checkbox.getAttribute("aria-checked"))
                assertEquals("true", disabled.getAttribute("aria-checked"))
                checkbox.focus()
                checkbox.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(code = "Space", bubbles = true, cancelable = true)))
                assertEquals(listOf(true, true), changes)
                first.checked = false
                host.render(size)
                assertEquals("true", checkbox.getAttribute("aria-checked"))
                assertEquals("false", disabled.getAttribute("aria-checked"))
            }
            first.toggle()
            selected.value.toggle()
            assertFalse(root.hasChildNodes())
        }

    @Test
    fun cyclingKeepsTheTypedStateAndDoesNotStealDisabledWheelInput() =
        withRoot { root ->
            val choices = CycleButtonState(listOf(listOf(1), listOf(2)), listOf(1))
            val scroll = mutableStateOf(true)
            val changes = mutableListOf<List<Int>>()
            val screen =
                UiDefinition {
                    CycleButton(
                        choices,
                        scrollEnabled = scroll.value,
                        modifier = Modifier.onCycle<String> { error("wrong type") }.onCycle(choices) { changes.add(it) },
                    )
                }
            mountWeb(screen, root, viewport).use { host ->
                val button = root.firstElementChild as HTMLButtonElement
                button.click()
                assertEquals("[2]", button.textContent)
                assertEquals("[2]", button.getAttribute("aria-valuetext"))
                val bounds = root.getBoundingClientRect()

                fun cycle() =
                    WheelEvent(
                        "wheel",
                        WheelEventInit(clientX = bounds.left.toInt() + 8, clientY = bounds.top.toInt() + 8, deltaY = -4.0, cancelable = true),
                    ).also(root::dispatchEvent)
                assertTrue(cycle().defaultPrevented)
                assertEquals("[1]", button.textContent)
                scroll.value = false
                host.render(viewport)
                assertFalse(cycle().defaultPrevented)
                button.focus()
                button.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(code = "ArrowLeft", bubbles = true, cancelable = true)))
                assertEquals(listOf(listOf(2), listOf(1), listOf(2)), changes)
                choices.value = listOf(1)
                host.render(viewport)
                assertEquals("[1]", button.textContent)
                assertEquals(3, changes.size)
            }
        }

    @Test
    fun sliderAdoptsNumbersWrittenByJavaScriptAndPreservesTheirSpelling() =
        withRoot { root ->
            val state = SliderState(0.0, -1e-7..1e21)

            fun screen() = UiDefinition { Slider("Range", state) }

            root.innerHTML = renderWebHtml(screen(), viewport)
            val button = root.firstElementChild as HTMLButtonElement
            // A JavaScript build can supply the initial document for a Wasm application.
            button.setAttribute("aria-valuemin", "-1e-7")
            button.setAttribute("aria-valuemax", "1e+21")
            button.setAttribute("aria-valuenow", "0")
            mountWeb(screen(), root, viewport).use { host ->
                assertSame(button, root.firstElementChild)
                assertEquals("-1e-7", button.getAttribute("aria-valuemin"))
                assertEquals("1e+21", button.getAttribute("aria-valuemax"))
                assertEquals("0", button.getAttribute("aria-valuenow"))
                assertEquals("0", button.getAttribute("aria-valuetext"))
                state.value = 1e-7
                host.render(viewport)
                assertEquals("1e-7", button.getAttribute("aria-valuenow"))
                assertEquals("1e-7", button.getAttribute("aria-valuetext"))
            }
        }

    @Test
    fun sliderMapsInclusiveEdgesAndExposesTheSnappedValue() =
        withRoot { root ->
            val slider = SliderState(0.0, -Double.MAX_VALUE..Double.MAX_VALUE, steps = 1)
            val changes = mutableListOf<Double>()

            fun screen() =
                UiDefinition {
                    Slider("Range", slider, modifier = Modifier.onSliderChange { changes.add(it) })
                }
            root.innerHTML = renderWebHtml(screen(), viewport)
            val button = root.firstElementChild as HTMLButtonElement
            slider.value = Double.MAX_VALUE
            assertNull(mountWebOrNull(screen(), root, viewport))
            slider.value = 0.0
            mountWeb(screen(), root, viewport).use {
                assertSame(button, root.firstElementChild)
                assertEquals("slider", button.getAttribute("role"))
                assertEquals(-Double.MAX_VALUE, button.getAttribute("aria-valuemin")?.toDouble())
                assertEquals(Double.MAX_VALUE, button.getAttribute("aria-valuemax")?.toDouble())
                root.pointer("pointerdown", 0)
                assertEquals(-Double.MAX_VALUE, slider.value)
                root.pointer("pointermove", 100)
                assertEquals(Double.MAX_VALUE, slider.value)
                root.pointer("pointermove", 200)
                root.pointer("pointerup", 200)
                assertEquals(Double.MAX_VALUE, button.getAttribute("aria-valuenow")?.toDouble())
                assertEquals("100%", button.style.getPropertyValue("--strata-position"))
                button.focus()
                button.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(code = "ArrowLeft", bubbles = true, cancelable = true)))
                assertEquals(listOf(-Double.MAX_VALUE, Double.MAX_VALUE, 0.0), changes)
                assertEquals("0", button.getAttribute("aria-valuetext"))
            }
        }

    @Test
    fun dragCannotCrossReplacementResizeOrTemporaryDisabling() =
        withRoot { root ->
            val original = SliderState(0.5)
            val current = mutableStateOf(original)
            val enabled = mutableStateOf(true)
            val definition = UiDefinition { Slider("Value", current.value, enabled = enabled.value) }
            mountWeb(definition, root, viewport).use { host ->
                fun staleDrag(update: () -> Unit) {
                    root.pointer("pointerdown", 0)
                    update()
                    root.pointer("pointermove", 50)
                    root.pointer("pointerup", 50)
                }
                staleDrag {
                    current.value = SliderState(0.25)
                    host.render(viewport)
                }
                assertEquals(0.0, original.value)
                assertEquals(0.25, current.value.value)
                staleDrag { host.render(IntSize(51, 32)) }
                assertEquals(0.0, current.value.value)
                staleDrag {
                    enabled.value = false
                    host.render(IntSize(51, 32))
                    enabled.value = true
                    host.render(IntSize(51, 32))
                }
                assertEquals(0.0, current.value.value)
                root.pointer("pointerdown", 50)
                root.pointer("pointerup", 50)
                assertEquals(1.0, current.value.value)
            }
        }

    private fun HTMLElement.pointer(
        type: String,
        x: Int,
    ) {
        val bounds = getBoundingClientRect()
        dispatchEvent(MouseEvent(type, MouseEventInit(clientX = bounds.left.toInt() + x, clientY = bounds.top.toInt() + 4, cancelable = true)))
    }

    private fun withRoot(test: (HTMLElement) -> Unit) {
        val root = document.createElement("div") as HTMLElement
        checkNotNull(document.body).appendChild(root)
        try {
            test(root)
        } finally {
            root.remove()
        }
    }
}

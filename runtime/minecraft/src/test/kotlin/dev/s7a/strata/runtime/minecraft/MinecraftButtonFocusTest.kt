package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Row
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Checks which action the player sees before pressing a key, independently of successful activation.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class MinecraftButtonFocusTest {
    private val normal = 0xFF202020.toInt()
    private val highlighted = 0xFF303030.toInt()
    private val disabled = 0xFF404040.toInt()

    @Test
    fun tabHighlightsTheActionAndSkipsAnInertButton() {
        val calls = mutableListOf<String>()
        val definition =
            UiDefinition("Choice") {
                Row {
                    Button("Preview", width = 60)
                    Button("Apply", width = 60, modifier = Modifier.onActivate { calls.add("apply") })
                    Button("Back", width = 60, modifier = Modifier.initialFocus().onActivate { calls.add("back") })
                }
            }
        createMinecraftUiHost(definition, MinecraftProfileFixture.create()).use { host ->
            host.attach()
            host.assertFaces(normal, normal, highlighted)
            host.press(KeyCode.Tab)
            host.assertFaces(normal, highlighted, normal)
            host.press(KeyCode.Space)
            host.press(KeyCode.Tab)
            host.assertFaces(normal, normal, highlighted)
            host.press(KeyCode.Enter)
            assertEquals(listOf("apply", "back"), calls)
            host.press(KeyCode.Tab)
            host.assertFaces(normal, highlighted, normal)
            host.dispatchPointer(PointerEvent.Press(IntOffset(10, 6), PointerButton.Primary))
            host.dispatchPointer(PointerEvent.Release(IntOffset(10, 6), PointerButton.Primary))
            host.dispatchPointer(PointerEvent.Move(IntOffset(0, 24)))
            // A primary press outside an accepting target lets the next layout restore initial focus.
            host.assertFaces(normal, normal, highlighted)
        }
    }

    @Test
    fun aCommittedBlockClearsTheHighlightWithoutGivingTheButtonItsOwnTabStop() {
        val enabled = ReactiveTestSource(true)
        val definition =
            UiDefinition("Availability") {
                Row {
                    Button("Apply", width = 60, enabled = enabled, modifier = Modifier.onActivate(enabled) {})
                    Button("Back", width = 60, modifier = Modifier.onActivate {})
                }
            }
        createMinecraftUiHost(definition, MinecraftProfileFixture.create()).use { host ->
            host.attach()
            host.assertFaces(normal, normal)
            host.press(KeyCode.Tab)
            host.assertFaces(highlighted, normal)
            host.dispatchPointer(PointerEvent.Move(IntOffset(4, 8)))
            host.dispatchPointer(PointerEvent.Move(IntOffset(0, 24)))
            host.assertFaces(highlighted, normal)
            enabled.publish(false)
            host.assertFaces(disabled, normal)
            assertEquals(InputResult.Ignored, host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Enter, 0)))
            host.press(KeyCode.Tab)
            host.assertFaces(disabled, highlighted)
            enabled.publish(true)
            host.assertFaces(normal, highlighted)
            host.press(KeyCode.Tab)
            host.assertFaces(highlighted, normal)
        }
    }

    private fun MinecraftUiHost.press(code: KeyCode) {
        assertEquals(InputResult.Consumed, dispatchKeyboard(KeyboardEvent.Press(code, 0)))
        dispatchKeyboard(KeyboardEvent.Release(code, 0))
    }

    private fun MinecraftUiHost.assertFaces(vararg expected: Int) {
        val viewport = IntSize(expected.size * 60, 20)
        val frame = frame(viewport)
        val pixels = rasterizeHeadless(frame.drawCommands, viewport).copyArgb()
        assertEquals(expected.toList(), expected.indices.map { pixels[it * 60 + 2] })
        assertEquals(expected.indices.map { it * 60 }, frame.semantics.map { it.bounds.left })
        assertEquals(expected.map { it == highlighted }, frame.semantics.map { it.owner?.focused })
    }
}

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Checkbox
import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onCapturedPointerEvent
import dev.s7a.strata.modifier.size
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks synchronous editor publication to both departing nodes and a surviving peer during cancellation.
 */
internal class MinecraftCaptureCleanupTest {
    @Test
    fun cancellationCanUpdateObserversBeforeTheirSubtreeDetaches() {
        for (remove in listOf(true, false)) {
            val visible = mutableStateOf(true)
            val field = TextFieldState("first")
            val area = TextAreaState("first")
            val checkbox = CheckboxState()
            var cancelled = 0
            val size = IntSize(100, 20)
            val viewport = IntSize(100, 80)
            val screen =
                UiDefinition {
                    if (visible.value) {
                        Column {
                            TextField(field, size)
                            TextArea(area, TextAreaViewport.Size(size))
                            Checkbox("Caption", checkbox)
                            Spacer(
                                Modifier.size(100, 20).onCapturedPointerEvent(onCancel = {
                                    cancelled++
                                    field.value = "changed"
                                    area.value = "changed"
                                    checkbox.checked = true
                                }) { _, _ -> InputResult.Consumed },
                            )
                        }
                    } else {
                        Spacer()
                    }
                }
            val peer = UiDefinition { TextField(field, size) }
            val profile = MinecraftProfileFixture.create()
            createMinecraftUiHost(peer, profile).use { survivor ->
                survivor.attach()
                survivor.frame(size)
                createMinecraftUiHost(screen, profile).use { host ->
                    host.attach()
                    host.frame(viewport)
                    assertEquals(InputResult.Consumed, host.dispatchPointer(PointerEvent.Press(IntOffset(5, 65), PointerButton.Primary)))
                    if (remove) {
                        visible.value = false
                        assertTrue(host.frame(viewport).semantics.isEmpty())
                        assertEquals(1, cancelled)
                    }
                }
                assertEquals(1, cancelled)
                assertEquals("changed", area.value)
                assertTrue(checkbox.checked)
                assertEquals(
                    UiText.Literal("changed"),
                    survivor
                        .frame(size)
                        .semantics
                        .single()
                        .semantics.label,
                )
            }
        }
    }
}

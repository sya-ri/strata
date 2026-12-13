@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Checkbox
import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.CycleButton
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.Slider
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.VirtualList
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.height
import dev.s7a.strata.modifier.onCheckedChange
import dev.s7a.strata.modifier.onCycle
import dev.s7a.strata.modifier.onSliderChange
import dev.s7a.strata.modifier.tooltip
import dev.s7a.strata.runtime.minecraft.MinecraftRemotePair.Companion.SIZE
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * Verifies shared source identity and view-specific input through the remote codec and retained host.
 */
internal class MinecraftRemoteSharedStateTest {
    @Test
    fun sharedControlsInvokeOnlyTheHandlerOfTheActivatedView() {
        val checked = CheckboxState()
        val slider = SliderState(0.0)
        val cycle = CycleButtonState(listOf("one", "two"))
        val received = mutableListOf<Int>()
        MinecraftRemotePair {
            Column {
                repeat(2) { view ->
                    Checkbox("Check", checked, modifier = Modifier.height(20).onCheckedChange { received.add(view) })
                    Slider("Amount", slider, width = 100, modifier = Modifier.height(20).onSliderChange { received.add(view) })
                    CycleButton(cycle, modifier = Modifier.height(20).onCycle(cycle) { received.add(view) })
                }
            }
        }.use { pair ->
            for (row in 0 until 6) {
                val view = row / 3
                val point = IntOffset(if (view == 0) 10 else 12, row * 20 + 5)
                pair.click(point.x, point.y)
                pair.host.dispatchPointer(PointerEvent.Release(point, PointerButton.Primary))
                pair.synchronize()
                pair.host.frame(SIZE)
                assertEquals(listOf(view), received, "Row $row")
                received.clear()
            }
            assertFalse(checked.checked)
            assertEquals("one", cycle.value)
        }
    }

    @Test
    fun aDisabledMirrorCannotSwallowAnEnabledEditorsDraft() {
        for (multiline in listOf(false, true)) {
            val field = TextFieldState()
            val area = TextAreaState()
            MinecraftRemotePair {
                Column {
                    for (enabled in listOf(true, false)) {
                        if (multiline) {
                            TextArea(area, TextAreaViewport.Lines(100, 2), enabled = enabled)
                        } else {
                            TextField(field, IntSize(100, 20), enabled = enabled)
                        }
                    }
                }
            }.use { pair ->
                pair.click(5, 5)
                pair.host.dispatchTextInput(TextInputEvent.Character('A'.code))
                pair.synchronize()
                assertEquals("A", if (multiline) area.value else field.value)
            }
        }
    }

    @Test
    fun editsPrecedeSharedControlActionsAfterSwappingTheEnabledViews() {
        val field = TextFieldState()
        val checked = CheckboxState()
        val active = mutableStateOf(0)
        val received = mutableListOf<Pair<Int, String>>()
        MinecraftRemotePair {
            Column {
                repeat(2) { view ->
                    val enabled = active.value == view
                    TextField(field, IntSize(100, 20), enabled = enabled)
                    Checkbox("Check", checked, enabled = enabled, modifier = Modifier.height(20).onCheckedChange { received.add(view to field.value) })
                }
            }
        }.use { pair ->
            for (view in listOf(0, 1, 0)) {
                active.value = view
                pair.synchronize()
                pair.host.frame(SIZE)
                val top = view * 40
                pair.click(5, top + 5)
                pair.host.dispatchPointer(PointerEvent.Release(IntOffset(5, top + 5), PointerButton.Primary))
                pair.host.dispatchTextInput(TextInputEvent.Character('Q'.code))
                pair.click(5, top + 25)
                pair.host.dispatchPointer(PointerEvent.Release(IntOffset(5, top + 25), PointerButton.Primary))
                pair.synchronize()
            }
            assertEquals(listOf(0 to "Q", 1 to "QQ", 0 to "QQQ"), received)
        }
    }

    @Test
    fun editorInsideAnInputTransparentTooltipCannotClaimTheVisibleEditorsDraft() {
        val field = TextFieldState()
        val size = IntSize(100, 20)
        MinecraftRemotePair {
            Column {
                TextField(field, size)
                Text("Details", modifier = Modifier.tooltip { Column { TextField(field, size) } })
            }
        }.use { pair ->
            pair.click(5, 5)
            pair.host.dispatchTextInput(TextInputEvent.Character('A'.code))
            pair.synchronize()
            assertEquals("A", field.value)
        }
    }

    @Test
    fun scrollingAShortRemoteListMovesFromItsVisibleOffsetAndRespectsItsBoundary() {
        for (shortFirst in listOf(false, true)) {
            val state = VirtualListState<Int>(ScrollState(initialOffset = 80.0))
            MinecraftRemotePair {
                Column {
                    for (short in listOf(shortFirst, shortFirst.not())) {
                        VirtualList(if (short) 4 else 100, { it }, { it }, state, IntSize(80, 20), 10) {
                            Text("Row $it")
                        }
                    }
                }
            }.use { pair ->
                val position = IntOffset(5, if (shortFirst) 5 else 25)
                assertEquals(80.0, state.scrollState.metrics.offset)
                pair.host.dispatchPointer(PointerEvent.Scroll(position, 0.0, 1.0))
                pair.synchronize()
                assertEquals(80.0, state.scrollState.metrics.offset)
                pair.host.frame(SIZE)
                pair.host.dispatchPointer(PointerEvent.Scroll(position, 0.0, -1.0))
                pair.synchronize()
                assertEquals(10.0, state.scrollState.metrics.offset)
                state.scrollState.scrollTo(80.0)
                pair.synchronize()
                pair.host.frame(SIZE)
                pair.click(position.x, position.y)
                val end = IntOffset(position.x, position.y + 10)
                pair.host.dispatchPointer(PointerEvent.Drag(end, PointerButton.Primary, 0.0, 10.0))
                pair.host.dispatchPointer(PointerEvent.Release(end, PointerButton.Primary))
                pair.synchronize()
                assertEquals(10.0, state.scrollState.metrics.offset)
            }
        }
    }
}

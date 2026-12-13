@file:Suppress("DEPRECATION") // Compatibility overloads and regression coverage retain the deprecated screen entry points.

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.component.Slider
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Verifies the common Minecraft Slider against version-owned track sampling policies.
 */
internal class MinecraftSliderTest {
    @Test
    fun keyboardAndPointerNavigateAcrossAnOverflowingSpan() {
        val state = SliderState(0.0, -Double.MAX_VALUE..Double.MAX_VALUE, steps = 1)
        host(100, state).use { host ->
            host.attach()
            host.frame(IntSize(100, 20))
            host.dispatchPointer(PointerEvent.Press(IntOffset(99, 10), PointerButton.Primary))
            host.dispatchPointer(PointerEvent.Release(IntOffset(99, 10), PointerButton.Primary))
            assertEquals(Double.MAX_VALUE, state.value)
            host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Left, scanCode = 0))
            assertEquals(0.0, state.value)
            host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Left, scanCode = 0))
            assertEquals(-Double.MAX_VALUE, state.value)
            host.frame(IntSize(100, 20))
        }
    }

    @Test
    fun collapsedTrackStopsTheCurrentDragUntilAnotherPress() {
        val state = SliderState(0.5)
        host(100, state).use { host ->
            val size = IntSize(100, 20)
            val start = IntOffset(4, 0)
            val end = IntOffset(96, 0)
            val drag = PointerEvent.Drag(end, PointerButton.Primary, 92.0, 0.0)
            val release = PointerEvent.Release(end, PointerButton.Primary)
            host.attach()
            host.frame(size)
            host.dispatchPointer(PointerEvent.Press(start, PointerButton.Primary))
            assertEquals(0.0, state.value)
            host.frame(IntSize(100, 0))
            host.dispatchPointer(drag)
            assertEquals(0.0, state.value)
            host.frame(size)
            host.dispatchPointer(drag)
            host.dispatchPointer(release)
            assertEquals(0.0, state.value)
            host.dispatchPointer(PointerEvent.Press(start, PointerButton.Primary))
            host.dispatchPointer(drag)
            host.dispatchPointer(release)
            assertEquals(1.0, state.value)
        }
    }

    @Test
    fun legacyAtlasBorderRetainsExactSourceAndDestinationSlices() {
        val host = host(width = 150)
        host.attach()

        val commands = host.frame(IntSize(150, 20)).drawCommands.filterIsInstance<DrawCommand.BlitImage>()
        assertEquals(
            listOf(
                IntRect(0, 0, 20, 20),
                IntRect(20, 0, 130, 20),
                IntRect(130, 0, 150, 20),
            ),
            commands.take(3).map { command -> command.destination },
        )
        assertEquals(
            listOf(
                IntRect(0, 0, 20, 20),
                IntRect(20, 0, 130, 20),
                IntRect(180, 0, 200, 20),
            ),
            commands.take(3).map { command -> command.source },
        )
        host.close()
    }

    @Test
    fun narrowTrackClampsBordersAndOmitsAnEmptyCenterSlice() {
        val host = host(width = 30)
        host.attach()

        val commands = host.frame(IntSize(30, 20)).drawCommands.filterIsInstance<DrawCommand.BlitImage>()
        assertEquals(
            listOf(IntRect(0, 0, 15, 20), IntRect(15, 0, 30, 20)),
            commands.take(2).map { command -> command.destination },
        )
        assertEquals(
            listOf(IntRect(0, 0, 15, 20), IntRect(185, 0, 200, 20)),
            commands.take(2).map { command -> command.source },
        )
        host.close()
    }

    private fun host(
        width: Int,
        state: SliderState = SliderState(0.5),
    ): MinecraftUiHost {
        val profile =
            MinecraftProfileFixture.create(
                normalSliderBorder = 20,
                normalSliderCenterMode = NineSliceCenterMode.Tiled,
                highlightedSliderBorder = 20,
                highlightedSliderCenterMode = NineSliceCenterMode.Tiled,
            )
        return createMinecraftUiHost(
            ScreenDefinition(UiText.Literal("slider")) {
                Slider("A", state, width = width)
            },
            profile,
        )
    }
}

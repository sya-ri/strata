@file:Suppress("DEPRECATION") // Compatibility overloads and regression coverage retain the deprecated screen entry points.

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.onCharacterInput
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.runtime.minecraft.MinecraftTextFieldFixture.fieldSize
import dev.s7a.strata.runtime.minecraft.MinecraftTextFieldFixture.host
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.UiText
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies the ASCII fixture's field geometry, styling, basic editing, and retained invalidation.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class MinecraftTextFieldTest {
    @Test
    fun positionalEditorsCanShareSwapAndRemoveStatesWhileMounted() {
        val a = TextFieldState("A")
        val b = TextFieldState("B")
        val states = mutableStateOf(listOf(a, b))
        val screen =
            ScreenDefinition("Shared editors") {
                Column {
                    for (state in states.value) TextField(state, fieldSize)
                }
            }
        val viewport = IntSize(200, 40)
        createMinecraftUiHost(screen, MinecraftProfileFixture.create()).use { host ->
            host.attach()

            fun values() = host.frame(viewport).semantics.map { it.semantics.label }
            assertEquals(listOf("A", "B").map { UiText.Literal(it) }, values())
            states.value = listOf(b, a)
            assertEquals(listOf("B", "A").map { UiText.Literal(it) }, values())
            states.value = listOf(a)
            assertEquals(listOf(UiText.Literal("A")), values())
            states.value = listOf(a, a)
            values()
            a.value = "C"
            assertEquals(listOf("C", "C").map { UiText.Literal(it) }, values())
        }
        a.value = "Detached"
        b.value = "Detached"
    }

    @Test
    fun missingGlyphsPreserveUnicodeInputAndBackspaceRemovesOneScalar() {
        val state = TextFieldState("A")
        val font = ResourceId("example", "unavailable")
        val definition = ScreenDefinition("Unicode") { TextField(state, fieldSize, font, modifier = Modifier.initialFocus()) }
        createMinecraftUiHost(definition, MinecraftProfileFixture.create()).use { field ->
            host(TextFieldState("A?"), Modifier.initialFocus()).use { ascii ->
                ascii.attach()
                field.attach()
                field.frame(fieldSize)
                assertSame(InputResult.Consumed, field.dispatchTextInput(TextInputEvent.Character(0x1F642)))
                assertEquals("A🙂", state.value)
                val frame = field.frame(fieldSize)
                assertEquals(
                    UiText.Literal(state.value),
                    frame.semantics
                        .single()
                        .semantics.label,
                )
                assertArrayEquals(
                    rasterizeHeadless(ascii.frame(fieldSize).drawCommands, fieldSize).copyArgb(),
                    rasterizeHeadless(frame.drawCommands, fieldSize).copyArgb(),
                )
                field.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Backspace, 0))
                assertEquals("A", state.value)
            }
        }
    }

    @Test
    fun longValueKeepsTheSameVisiblePixelsAndEndEditingAsItsSuffix() {
        val value = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".repeat(631).take(16_384)
        val state = TextFieldState(value, maxLength = value.length)
        val suffix = value.takeLast(64)
        host(state, Modifier.initialFocus()).use { longHost ->
            host(TextFieldState(suffix, maxLength = suffix.length), Modifier.initialFocus()).use { suffixHost ->
                longHost.attach()
                suffixHost.attach()
                assertArrayEquals(
                    rasterizeHeadless(suffixHost.frame(fieldSize).drawCommands, fieldSize).copyArgb(),
                    rasterizeHeadless(longHost.frame(fieldSize).drawCommands, fieldSize).copyArgb(),
                )
                longHost.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Backspace, 0))
                assertEquals(value.dropLast(1), state.value)
                assertEquals(
                    UiText.Literal(state.value),
                    longHost
                        .frame(fieldSize)
                        .semantics
                        .single()
                        .semantics.label,
                )
            }
        }
    }

    @Test
    fun unfocusedFieldUsesExactSpriteEditBoxColorsAndSemantics() {
        val state = TextFieldState("A")
        val host = host(state)
        host.attach()

        val frame = host.frame(fieldSize)
        assertEquals(fieldSize, frame.size)
        assertEquals(3, frame.drawCommands.size)
        val sprite = frame.drawCommands.first() as DrawCommand.BlitImage
        assertEquals(fieldSize, sprite.image.size)
        assertEquals(
            SemanticsRole.TextField,
            frame.semantics
                .single()
                .semantics.role,
        )
        assertEquals(
            UiText.Literal("A"),
            frame.semantics
                .single()
                .semantics.label,
        )
        val image = rasterizeHeadless(frame.drawCommands, fieldSize)
        assertEquals(0xFFE0E0E0.toInt(), image.argbAt(4, 6))
        assertEquals(0xFF383838.toInt(), image.argbAt(5, 7))
        host.close()
    }

    @Test
    fun explicitlySizedFieldUsesVerticalNineSliceAndCenteredText() {
        val state = TextFieldState("A")
        val compactSize = IntSize(200, 15)
        val host = host(state, size = compactSize)
        host.use { _ ->
            host.attach()
            val frame = host.frame(compactSize)
            val commands = frame.drawCommands.map { command -> command as DrawCommand.BlitImage }
            assertEquals(
                listOf(
                    IntRect(0, 0, 200, 1),
                    IntRect(0, 1, 200, 14),
                    IntRect(0, 14, 200, 15),
                ),
                commands.take(3).map { command -> command.destination },
            )
            assertEquals(
                listOf(
                    IntRect(0, 0, 200, 1),
                    IntRect(0, 1, 200, 14),
                    IntRect(0, 19, 200, 20),
                ),
                commands.take(3).map { command -> command.source },
            )
            val image = rasterizeHeadless(frame.drawCommands, compactSize)
            assertEquals(0xFFE0E0E0.toInt(), image.argbAt(4, 3))
            assertEquals(0xFF383838.toInt(), image.argbAt(5, 4))
        }

        host(state, size = IntSize(8, 15)).use { tiny ->
            tiny.attach()
            val collapsed = tiny.frame(IntSize(8, 15))
            assertEquals(
                UiText.Literal("A"),
                collapsed.semantics
                    .single()
                    .semantics.label,
            )
            assertTrue(collapsed.drawCommands.filterIsInstance<DrawCommand.BlitImage>().all { it.image.size == fieldSize })
            assertSame(InputResult.Ignored, tiny.dispatchPointer(PointerEvent.Press(IntOffset(2, 2), PointerButton.Primary)))
            val restored = tiny.frame(fieldSize)
            assertEquals(
                fieldSize,
                restored.semantics
                    .single()
                    .bounds.size,
            )
            assertEquals(0xFFE0E0E0.toInt(), rasterizeHeadless(restored.drawCommands, fieldSize).argbAt(4, 6))
        }
        val invalid = host(state, size = IntSize(0, 15))
        invalid.attach()
        val rejected = invalid.frame(IntSize(80, 20))
        assertTrue(rejected.drawCommands.isEmpty())
        assertTrue(rejected.semantics.isEmpty())
        invalid.close()
    }

    @Test
    fun focusedEmptyFieldUsesTheNativeAppendCursorGlyphAndSelectedTextStyle() {
        val compactSize = IntSize(200, 15)
        val state = TextFieldState("", maxLength = 16)
        host(state, Modifier.initialFocus(), compactSize, TextStyle.Normal).use { host ->
            host.attach()
            val commands = host.frame(compactSize).drawCommands
            assertTrue(commands.all { command -> command is DrawCommand.BlitImage })
            assertEquals(
                listOf(IntRect(5, 4, 13, 12), IntRect(4, 3, 12, 11)),
                commands.takeLast(2).map { command -> (command as DrawCommand.BlitImage).destination },
            )
            val cursorCommands = commands.takeLast(2).map { command -> command as DrawCommand.BlitImage }
            assertTrue(cursorCommands[0].image.copyArgb().contains(0xFF3F3F3F.toInt()))
            assertTrue(cursorCommands[1].image.copyArgb().contains(0xFFFFFFFF.toInt()))
        }
    }

    @Test
    fun primaryPressFocusesWithoutConsumingAndEditorHandlesTypedKeys() {
        val state = TextFieldState("AB", maxLength = 4)
        val host = host(state)
        host.attach()
        host.frame(fieldSize)

        assertSame(InputResult.Ignored, host.dispatchPointer(PointerEvent.Press(IntOffset(4, 10), PointerButton.Primary)))
        assertSame(InputResult.Consumed, host.dispatchTextInput(TextInputEvent.Character('C'.code)))
        assertEquals("CAB", state.value)
        assertSame(InputResult.Consumed, host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.End, 0)))
        assertSame(InputResult.Consumed, host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Backspace, 0)))
        assertEquals("CA", state.value)
        assertSame(InputResult.Consumed, host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Home, 0)))
        assertSame(InputResult.Consumed, host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Delete, 0)))
        assertEquals("A", state.value)

        val focused = host.frame(fieldSize)
        assertEquals(0xFF606060.toInt(), rasterizeHeadless(focused.drawCommands, fieldSize).argbAt(0, 0))
        host.close()
    }

    @Test
    fun focusedModifierCanOverrideBuiltInCharacterEditing() {
        val state = TextFieldState("A")
        var intercepted = 0
        val modifier =
            Modifier
                .initialFocus()
                .onCharacterInput {
                    intercepted += 1
                    InputResult.Consumed
                }
        val host = host(state, modifier)
        host.attach()
        host.frame(fieldSize)

        assertSame(InputResult.Consumed, host.dispatchTextInput(TextInputEvent.Character('B'.code)))
        assertEquals(1, intercepted)
        assertEquals("A", state.value)
        host.close()
    }

    @Test
    fun backspaceThenInsertionMovesTheCursorOnlyOnce() {
        val state = TextFieldState("ABC")
        host(state, Modifier.initialFocus()).use { host ->
            host.attach()
            host.frame(fieldSize)
            host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Backspace, 0))
            host.dispatchTextInput(TextInputEvent.Character('D'.code))
            assertEquals("ABD", state.value)
        }
    }

    @Test
    fun pointerCursorPlacementStartsAtTheVisibleScrolledText() {
        val state = TextFieldState("AAAAAAA")
        val compactSize = IntSize(12, 20)
        host(state, Modifier.initialFocus(), compactSize).use { host ->
            host.attach()
            host.frame(compactSize)
            host.dispatchPointer(PointerEvent.Press(IntOffset(4, 10), PointerButton.Primary))
            host.dispatchTextInput(TextInputEvent.Character('B'.code))
            assertEquals("AAAAABAA", state.value)
        }
    }

    @Test
    fun explicitDefaultFontOverloadsRetainTextAndFieldPixels() {
        val font = ResourceId("minecraft", "default")
        val textSize = IntSize(2, 9)
        val profile = MinecraftProfileFixture.create()
        val implicitText = createMinecraftUiHost(ScreenDefinition("implicit text") { Text("A") }, profile)
        val explicitText = createMinecraftUiHost(ScreenDefinition("explicit text") { Text("A", font = font) }, profile)
        val unresolvedText = createMinecraftUiHost(ScreenDefinition("unresolved text") { Text(UiText.Literal("A"), font = font) }, profile)
        val implicitField = host(TextFieldState("A"))
        val explicitField = createMinecraftUiHost(ScreenDefinition("explicit field") { TextField(TextFieldState("A"), font = font) }, profile)
        val sizedField = createMinecraftUiHost(ScreenDefinition("sized field") { TextField(TextFieldState("A"), fieldSize, font) }, profile)
        val hosts = listOf(implicitText, explicitText, unresolvedText, implicitField, explicitField, sizedField)
        try {
            hosts.forEach(MinecraftUiHost::attach)
            val textPixels = rasterizeHeadless(implicitText.frame(textSize).drawCommands, textSize).copyArgb()
            assertTrue(textPixels.contentEquals(rasterizeHeadless(explicitText.frame(textSize).drawCommands, textSize).copyArgb()))
            assertTrue(textPixels.contentEquals(rasterizeHeadless(unresolvedText.frame(textSize).drawCommands, textSize).copyArgb()))
            val fieldPixels = rasterizeHeadless(implicitField.frame(fieldSize).drawCommands, fieldSize).copyArgb()
            assertTrue(fieldPixels.contentEquals(rasterizeHeadless(explicitField.frame(fieldSize).drawCommands, fieldSize).copyArgb()))
            assertTrue(fieldPixels.contentEquals(rasterizeHeadless(sizedField.frame(fieldSize).drawCommands, fieldSize).copyArgb()))
        } finally {
            hosts.forEach(MinecraftUiHost::close)
        }
    }

    @Test
    fun externalStateWritesInvalidatePaintAndSemanticsOnce() {
        val state = TextFieldState("A")
        val host = host(state)
        host.attach()
        val first = host.frame(fieldSize)
        state.value = "B"
        val second = host.frame(fieldSize)
        assertEquals(
            UiText.Literal("B"),
            second.semantics
                .single()
                .semantics.label,
        )
        assertTrue(second.drawCommands != first.drawCommands)
        state.value = "B"
        val equal = host.frame(fieldSize)
        assertEquals(second.drawCommands, equal.drawCommands)
        host.close()
    }
}

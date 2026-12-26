package dev.s7a.strata.runtime.minecraft.fabric.mixin.lifecycle

import com.mojang.blaze3d.platform.InputConstants
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.runtime.minecraft.fabric.WorldInput
import dev.s7a.strata.runtime.minecraft.fabric.mapMinecraftKeyPress
import dev.s7a.strata.runtime.minecraft.fabric.mapMinecraftKeyRelease
import net.minecraft.client.KeyboardHandler
import net.minecraft.client.Minecraft
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

/**
 * Maps the native input record before the gameplay key handler sees an editor's keystrokes.
 */
@Mixin(KeyboardHandler::class)
private abstract class WorldKeyboardMixin {
    @Inject(method = ["keyPress"], at = [At("HEAD")], cancellable = true)
    private fun strataWorldKey(
        window: Long,
        action: Int,
        event: KeyEvent,
        callback: CallbackInfo,
    ) {
        val client = Minecraft.getInstance()
        if (WorldInput.hasFocus.not() || window != client.window.handle()) return
        val mapped = if (action == InputConstants.RELEASE) mapMinecraftKeyRelease(event.key(), event.scancode(), event.modifiers()) else mapMinecraftKeyPress(event.key(), event.scancode(), event.modifiers())
        if (mapped != null && WorldInput.key(mapped)) callback.cancel()
    }

    @Inject(method = ["charTyped"], at = [At("HEAD")], cancellable = true)
    private fun strataWorldCharacter(
        window: Long,
        event: CharacterEvent,
        callback: CallbackInfo,
    ) {
        val client = Minecraft.getInstance()
        if (WorldInput.hasFocus.not() || window != client.window.handle()) return
        val codePoint = event.codepoint()
        if (Character.isValidCodePoint(codePoint).not() || codePoint in 0xD800..0xDFFF) return
        if (WorldInput.text(TextInputEvent.Character(codePoint))) callback.cancel()
    }
}

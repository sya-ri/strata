package dev.s7a.strata.runtime.minecraft.fabric.mixin.lifecycle

import com.mojang.blaze3d.platform.InputConstants
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.runtime.minecraft.fabric.WorldInput
import dev.s7a.strata.runtime.minecraft.fabric.mapMinecraftKeyPress
import dev.s7a.strata.runtime.minecraft.fabric.mapMinecraftKeyRelease
import net.minecraft.client.KeyboardHandler
import net.minecraft.client.Minecraft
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
        key: Int,
        scanCode: Int,
        action: Int,
        modifiers: Int,
        callback: CallbackInfo,
    ) {
        val client = Minecraft.getInstance()
        if (WorldInput.hasFocus.not() || window != client.window.window) return
        val mapped = if (action == InputConstants.RELEASE) mapMinecraftKeyRelease(key, scanCode, modifiers) else mapMinecraftKeyPress(key, scanCode, modifiers)
        if (mapped != null && WorldInput.key(mapped)) callback.cancel()
    }

    @Inject(method = ["charTyped"], at = [At("HEAD")], cancellable = true)
    private fun strataWorldCharacter(
        window: Long,
        codePoint: Int,
        modifiers: Int,
        callback: CallbackInfo,
    ) {
        val client = Minecraft.getInstance()
        if (WorldInput.hasFocus.not() || window != client.window.window) return
        if (Character.isValidCodePoint(codePoint).not() || codePoint in 0xD800..0xDFFF) return
        if (WorldInput.text(TextInputEvent.Character(codePoint))) callback.cancel()
    }
}

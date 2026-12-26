package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.InputConstants
import dev.s7a.strata.integration.minecraft.fabric.mixin.canvas.WorldButtonTestAccess
import dev.s7a.strata.integration.minecraft.fabric.mixin.canvas.WorldCharacterTestAccess
import dev.s7a.strata.runtime.minecraft.fabric.mixin.lifecycle.FabricUiMouseAccess
import net.minecraft.client.Minecraft
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.client.input.PreeditEvent

/**
 * Exercises native callbacks on the test client's render thread.
 */
internal object WorldTestInput {
    /**
     * Delivers a native editing command and release.
     */
    fun key(key: Int) {
        val client = Minecraft.getInstance()
        val keyboard = WorldCharacterTestAccess::class.java.cast(client.keyboardHandler)
        for (action in listOf(InputConstants.PRESS, InputConstants.RELEASE)) {
            keyboard.strataTestKey(client.window.handle(), action, testKeyEvent(key, 0, 0))
        }
    }

    /**
     * Sends one native wheel notch to the game window or a deliberately unrelated handle.
     */
    fun scroll(foreignWindow: Boolean = false) {
        val client = Minecraft.getInstance()
        val mouse = FabricUiMouseAccess::class.java.cast(client.mouseHandler)
        val window = if (foreignWindow) 0L else client.window.handle()
        mouse.strataScroll(window, 0.0, 1.0)
    }

    /**
     * Sends a mouse action without relying on an operating system cursor.
     */
    fun button(
        down: Boolean,
        button: Int = InputConstants.MOUSE_BUTTON_LEFT,
    ) {
        val client = Minecraft.getInstance()
        val action = if (down) InputConstants.PRESS else InputConstants.RELEASE
        val mouse = WorldButtonTestAccess::class.java.cast(client.mouseHandler)
        mouse.strataTestButton(client.window.handle(), MouseButtonInfo(button, 0), action)
    }

    /**
     * Verifies native composition before sending the committed scalar.
     */
    fun typeSample(preedit: () -> String?) {
        val client = Minecraft.getInstance()
        check(nativeTextInputEnabled(client)) { "The active editor did not enable native text input." }
        val keyboard = client.keyboardHandler
        // The callback changed from a private method to a public one across the supported clients.
        val callback =
            keyboard.javaClass.declaredMethods.single {
                it.isSynthetic.not() && it.parameterTypes.contentEquals(arrayOf(Long::class.javaPrimitiveType, PreeditEvent::class.java))
            }
        check(callback.trySetAccessible())
        val event = PreeditEvent("日🙂", 3, listOf("日", "🙂"), 1)
        callback.invoke(keyboard, client.window.handle(), event)
        check(preedit() == event.fullText()) { "Native preedit did not reach the active text field." }
        callback.invoke(keyboard, client.window.handle(), null)
        type('日'.code)
    }

    /**
     * Reads the loaded client's input mode on its owner thread.
     */
    fun nativeTextInputEnabled(minecraft: Minecraft): Boolean {
        val manager = minecraft.textInputManager()
        val enabled = manager.javaClass.getDeclaredField("textInputEnabled")
        check(enabled.trySetAccessible()) { "Native text-input state is inaccessible to the loaded test." }
        return enabled.getBoolean(manager)
    }

    /**
     * Types a Unicode scalar through the native character event.
     */
    fun type(codePoint: Int) {
        val client = Minecraft.getInstance()
        val keyboard = WorldCharacterTestAccess::class.java.cast(client.keyboardHandler)
        keyboard.strataTestCharacter(client.window.handle(), CharacterEvent(codePoint))
    }
}

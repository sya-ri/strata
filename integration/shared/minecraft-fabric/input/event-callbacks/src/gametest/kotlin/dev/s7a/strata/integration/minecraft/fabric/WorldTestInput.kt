package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.InputConstants
import dev.s7a.strata.integration.minecraft.fabric.mixin.canvas.WorldButtonTestAccess
import dev.s7a.strata.integration.minecraft.fabric.mixin.canvas.WorldCharacterTestAccess
import dev.s7a.strata.runtime.minecraft.fabric.mixin.lifecycle.FabricUiMouseAccess
import net.minecraft.client.Minecraft
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonInfo

/**
 * Exercises native callbacks on the test client's render thread.
 */
internal object WorldTestInput {
    /**
     * Delivers a native editing command and release.
     */
    fun backspace() {
        val client = Minecraft.getInstance()
        val keyboard = WorldCharacterTestAccess::class.java.cast(client.keyboardHandler)
        for (action in listOf(InputConstants.PRESS, InputConstants.RELEASE)) {
            keyboard.strataTestKey(client.window.handle(), action, KeyEvent(InputConstants.KEY_BACKSPACE, 0, 0))
        }
    }

    /**
     * Sends one native wheel notch.
     */
    fun scroll() {
        val client = Minecraft.getInstance()
        val mouse = FabricUiMouseAccess::class.java.cast(client.mouseHandler)
        mouse.strataScroll(client.window.handle(), 0.0, 1.0)
    }

    /**
     * Sends a primary mouse action without relying on an operating system cursor.
     */
    fun button(down: Boolean) {
        val client = Minecraft.getInstance()
        val action = if (down) InputConstants.PRESS else InputConstants.RELEASE
        val mouse = WorldButtonTestAccess::class.java.cast(client.mouseHandler)
        mouse.strataTestButton(client.window.handle(), MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), action)
    }

    /**
     * Types a Unicode scalar through the native character event.
     */
    fun type(codePoint: Int) {
        val client = Minecraft.getInstance()
        val keyboard = WorldCharacterTestAccess::class.java.cast(client.keyboardHandler)
        keyboard.strataTestCharacter(client.window.handle(), CharacterEvent(codePoint, 0))
    }
}

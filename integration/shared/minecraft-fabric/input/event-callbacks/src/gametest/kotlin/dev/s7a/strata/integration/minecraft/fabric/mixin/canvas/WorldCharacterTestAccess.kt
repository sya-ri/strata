package dev.s7a.strata.integration.minecraft.fabric.mixin.canvas

import net.minecraft.client.KeyboardHandler
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.gen.Invoker

/**
 * Sends committed text through the native keyboard callback.
 */
@Mixin(KeyboardHandler::class)
internal interface WorldCharacterTestAccess {
    /**
     * Invokes the physical key handler on the client thread.
     */
    @Invoker("keyPress")
    fun strataTestKey(
        window: Long,
        action: Int,
        event: KeyEvent,
    )

    /**
     * Delivers one character to the active window.
     */
    @Invoker("charTyped")
    fun strataTestCharacter(
        window: Long,
        event: CharacterEvent,
    )
}

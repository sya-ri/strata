package dev.s7a.strata.integration.minecraft.fabric.mixin.canvas

import net.minecraft.client.KeyboardHandler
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
        key: Int,
        scan: Int,
        action: Int,
        modifiers: Int,
    )

    /**
     * Delivers one character to the active window.
     */
    @Invoker("charTyped")
    fun strataTestCharacter(
        window: Long,
        codePoint: Int,
        modifiers: Int,
    )
}

package dev.s7a.strata.integration.minecraft.fabric.mixin.canvas

import net.minecraft.client.MouseHandler
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.gen.Invoker

/**
 * Exercises the native mouse callback, including game binding updates on unconsumed presses.
 */
@Mixin(MouseHandler::class)
internal interface WorldButtonTestAccess {
    /**
     * Sends one physical action to the loaded client's own window.
     */
    @Invoker("onPress")
    fun strataTestButton(
        window: Long,
        button: Int,
        action: Int,
        modifiers: Int,
    )
}

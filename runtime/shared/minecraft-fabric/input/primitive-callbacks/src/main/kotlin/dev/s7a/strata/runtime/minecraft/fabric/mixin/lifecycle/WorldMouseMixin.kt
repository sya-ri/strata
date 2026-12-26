package dev.s7a.strata.runtime.minecraft.fabric.mixin.lifecycle

import com.mojang.blaze3d.platform.InputConstants
import dev.s7a.strata.runtime.minecraft.fabric.WorldInput
import net.minecraft.client.Minecraft
import net.minecraft.client.MouseHandler
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

/**
 * Gives interactive world panels first refusal before vanilla changes attack or use bindings.
 */
@Mixin(MouseHandler::class)
private abstract class WorldMouseMixin {
    @Inject(method = ["onPress"], at = [At("HEAD")], cancellable = true)
    private fun strataWorldButton(
        window: Long,
        button: Int,
        action: Int,
        modifiers: Int,
        callback: CallbackInfo,
    ) {
        val client = Minecraft.getInstance()
        if (window != client.window.window) return
        if (WorldInput.button(button, action == InputConstants.PRESS)) callback.cancel()
    }
}

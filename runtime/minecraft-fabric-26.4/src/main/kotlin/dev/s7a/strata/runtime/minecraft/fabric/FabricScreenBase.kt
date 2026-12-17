package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * Adapts the native extractor to the explicit coordinates used by both screens and HUDs.
 */
public abstract class FabricScreenBase internal constructor(
    title: Component,
) : Screen(title) {
    final override fun extractRenderState(graphics: GuiGraphicsExtractor) {
        extractRenderState(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks())
    }

    final override fun extractBackground(graphics: GuiGraphicsExtractor) {
        extractBackground(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks())
    }

    /**
     * Extracts the foreground at the current native or HUD pointer.
     */
    public abstract fun extractRenderState(
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
        partialTick: Float,
    )

    /**
     * Extracts the background at the current native or HUD pointer.
     */
    public abstract fun extractBackground(
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
        partialTick: Float,
    )
}

package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * Adapts native extraction callbacks for the deterministic Screen fixture.
 */
internal abstract class ReferenceScreen(
    title: Component,
) : Screen(title) {
    final override fun extractBackground(
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
        partialTick: Float,
    ) {
        if (drawBackground(graphics) == null) super.extractBackground(graphics, mouseX, mouseY, partialTick)
    }

    /**
     * Submits the fixture background to the current frame.
     */
    protected open fun drawBackground(graphics: GuiGraphicsExtractor): Unit? = null

    final override fun extractRenderState(
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
        partialTick: Float,
    ) {
        if (drawRenderState(graphics) == null) super.extractRenderState(graphics, mouseX, mouseY, partialTick)
    }

    /**
     * Submits the fixture foreground to the current frame.
     */
    protected open fun drawRenderState(graphics: GuiGraphicsExtractor): Unit? = null
}

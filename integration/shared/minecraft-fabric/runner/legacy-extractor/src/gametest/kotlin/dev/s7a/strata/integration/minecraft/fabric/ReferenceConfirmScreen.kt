package dev.s7a.strata.integration.minecraft.fabric

import it.unimi.dsi.fastutil.booleans.BooleanConsumer
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.ConfirmScreen
import net.minecraft.network.chat.Component

/**
 * Adapts native extraction callbacks for the deterministic ConfirmScreen fixture.
 */
internal abstract class ReferenceConfirmScreen(
    callback: BooleanConsumer,
    title: Component,
    body: Component,
) : ConfirmScreen(callback, title, body) {
    final override fun extractBackground(
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
        partialTick: Float,
    ) = drawBackground(graphics)

    /**
     * Submits the fixture background to the current frame.
     */
    protected abstract fun drawBackground(graphics: GuiGraphicsExtractor)
}

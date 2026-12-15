package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen

/**
 * Adapts native extraction callbacks for the deterministic SocialInteractionsScreen fixture.
 */
internal abstract class ReferenceSocialInteractionsScreen : SocialInteractionsScreen() {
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

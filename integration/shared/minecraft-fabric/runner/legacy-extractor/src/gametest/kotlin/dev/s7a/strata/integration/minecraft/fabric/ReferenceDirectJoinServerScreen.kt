package dev.s7a.strata.integration.minecraft.fabric

import it.unimi.dsi.fastutil.booleans.BooleanConsumer
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.DirectJoinServerScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.multiplayer.ServerData

/**
 * Adapts native extraction callbacks for the deterministic DirectJoinServerScreen fixture.
 */
internal abstract class ReferenceDirectJoinServerScreen(
    parent: Screen,
    callback: BooleanConsumer,
    data: ServerData,
) : DirectJoinServerScreen(parent, callback, data) {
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

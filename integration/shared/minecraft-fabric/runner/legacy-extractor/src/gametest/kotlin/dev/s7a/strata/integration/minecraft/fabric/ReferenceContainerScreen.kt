package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu

/**
 * Adapts native extraction callbacks for the deterministic ContainerScreen fixture.
 */
internal abstract class ReferenceContainerScreen(
    menu: ChestMenu,
    inventory: Inventory,
    title: Component,
) : ContainerScreen(menu, inventory, title) {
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

package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.inventory.SlotWidget
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.SimpleContainer
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/**
 * Independent native tooltip oracle using the game's original container-screen implementation.
 *
 * The private menu and copied stacks belong only to this client-thread fixture; no server inventory is mutated.
 * The black plane isolates the native final item/tooltip stratum from the production scene's masked Slot content.
 */
internal class MinecraftSlotTooltipReferenceScreen(
    stack: ItemStack?,
    carriedSnapshot: ItemStack,
) : AbstractContainerScreen<InventoryMenu>(
        InventoryMenu(checkNotNull(Minecraft.getInstance().player).inventory, false, checkNotNull(Minecraft.getInstance().player)),
        checkNotNull(Minecraft.getInstance().player).inventory,
        Component.empty(),
    ) {
    /**
     * Completed native submissions observed only on the client thread.
     */
    internal var frames: Long = 0L
        private set

    private val reference = stack?.let { HoveredSlot(it, Minecraft.getInstance()) }

    init {
        menu.carried = carriedSnapshot.copy()
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor) {
        graphics.fill(0, 0, width, height, BLACK)
        super.extractCarriedItem(graphics)
        reference?.submit(graphics)
        frames += 1L
    }

    override fun removed() = Unit

    private class HoveredSlot(
        stack: ItemStack,
        client: Minecraft,
    ) : SlotWidget(Slot(SimpleContainer(stack.copy()), 0, 0, 0, Slot.Section.INVENTORY), client, 0, 0, 0, defaultTooltip(client)) {
        override fun isHovered(): Boolean = true

        fun submit(graphics: GuiGraphicsExtractor) {
            extractTooltipForNextRenderPass(graphics)
        }
    }

    private companion object {
        private const val BLACK = 0xFF000000.toInt()
    }
}

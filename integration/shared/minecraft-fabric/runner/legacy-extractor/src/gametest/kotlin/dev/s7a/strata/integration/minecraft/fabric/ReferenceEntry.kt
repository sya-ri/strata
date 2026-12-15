package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ObjectSelectionList

/**
 * Adapts native extraction callbacks for the deterministic Entry fixture.
 */
internal abstract class ReferenceEntry<T : ObjectSelectionList.Entry<T>> : ObjectSelectionList.Entry<T>() {
    final override fun extractContent(
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
        hovered: Boolean,
        partialTick: Float,
    ) = drawContent(graphics)

    /**
     * Submits the fixture content to the current frame.
     */
    protected abstract fun drawContent(graphics: GuiGraphicsExtractor)
}

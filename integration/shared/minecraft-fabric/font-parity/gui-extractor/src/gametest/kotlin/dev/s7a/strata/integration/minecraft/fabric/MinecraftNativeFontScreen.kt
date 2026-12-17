package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component

/**
 * Native Minecraft text extraction oracle for the shared original-font scene.
 * It borrows the game's font manager and never consumes a portable draw command or raster.
 */
internal class MinecraftNativeFontScreen : ReferenceScreen(Component.literal("Independent native font oracle")) {
    override fun drawBackground(graphics: GuiGraphicsExtractor) {
        MinecraftNativeFontScene.background(graphics)
    }

    override fun drawRenderState(graphics: GuiGraphicsExtractor) {
        MinecraftNativeFontScene.text(graphics)
    }
}

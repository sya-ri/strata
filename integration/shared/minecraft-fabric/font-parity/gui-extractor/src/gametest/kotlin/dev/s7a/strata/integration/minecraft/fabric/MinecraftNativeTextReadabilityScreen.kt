package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component

/**
 * Draws the readability literals through Minecraft's ordinary default-font Component path on the client thread.
 * The screen owns no font, texture, or portable data; it only borrows the active native renderer.
 */
internal class MinecraftNativeTextReadabilityScreen : ReferenceScreen(Component.literal("Native default font readability")) {
    override fun drawBackground(graphics: GuiGraphicsExtractor) {
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), MinecraftTextReadabilityScene.BACKGROUND)
    }

    override fun drawRenderState(graphics: GuiGraphicsExtractor) {
        MinecraftTextReadabilityScene.rows.forEach { row ->
            graphics.text(
                Minecraft.getInstance().font,
                Component.literal(row.text),
                MinecraftTextReadabilityScene.LEFT,
                row.top,
                MinecraftTextReadabilityScene.foreground.value,
                false,
            )
        }
    }
}

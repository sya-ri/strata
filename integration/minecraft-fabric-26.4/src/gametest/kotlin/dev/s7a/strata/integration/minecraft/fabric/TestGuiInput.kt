package dev.s7a.strata.integration.minecraft.fabric

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent

/**
 * Vanilla textured GUI program used by the reference screens.
 */
internal val testGuiPipeline get() = GuiPipeline.TEXTURED

/**
 * Synthesizes a single physical key transition without auto-repeat.
 */
internal fun testKeyEvent(
    key: Int,
    scan: Int,
    modifiers: Int,
): KeyEvent = KeyEvent(key, scan, modifiers, false)

/**
 * Performs one extraction using the zero pointer coordinates of the test graphics.
 */
internal fun extractTestScreen(
    screen: Screen,
    graphics: GuiGraphicsExtractor,
) {
    screen.extractRenderState(graphics)
}

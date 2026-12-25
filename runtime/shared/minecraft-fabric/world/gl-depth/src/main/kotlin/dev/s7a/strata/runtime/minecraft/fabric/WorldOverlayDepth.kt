package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.blaze3d.systems.RenderSystem
import org.lwjgl.opengl.GL11

/**
 * Legacy NO_DEPTH_TEST leaves the previous GL state untouched. Weather can leave depth testing enabled.
 * Borrow it once for the entire overlay pass and restore it before handing control back to the game.
 */
@JvmSynthetic
internal fun FabricWorldDisplays.drawOverlays() {
    if (hasOverlays.not()) return
    val depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
    try {
        RenderSystem.disableDepthTest()
        flushOverlays()
    } finally {
        if (depth) RenderSystem.enableDepthTest()
    }
}

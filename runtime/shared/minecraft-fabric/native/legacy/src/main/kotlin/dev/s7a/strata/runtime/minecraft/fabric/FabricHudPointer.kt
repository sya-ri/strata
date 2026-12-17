package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntOffset
import net.minecraft.client.Minecraft

/**
 * Returns the current mouse position in logical GUI coordinates on the client thread.
 */
internal fun fabricHudPointer(client: Minecraft): IntOffset {
    val window = client.window
    return IntOffset(
        (client.mouseHandler.xpos() * window.guiScaledWidth / maxOf(1, window.screenWidth)).toInt(),
        (client.mouseHandler.ypos() * window.guiScaledHeight / maxOf(1, window.screenHeight)).toInt(),
    )
}

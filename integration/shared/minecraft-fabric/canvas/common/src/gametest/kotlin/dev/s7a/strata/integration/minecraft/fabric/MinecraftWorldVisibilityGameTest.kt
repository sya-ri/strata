package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.client.Minecraft
import javax.imageio.ImageIO

/**
 * Exercises reentry with real world transforms, texture storage and pending UI state.
 */
internal object MinecraftWorldVisibilityGameTest {
    private val size = IntSize(24, 12)
    private val style = WorldDisplayStyle(affectedByLight = false)

    /**
     * Borrows the display suite's panel list, camera pose and viewport. The caller releases every panel.
     */
    fun run(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        var evaluations = 0
        val color = context.onClient { mutableStateOf(ArgbColor(0xFFFF00FF.toInt())) }
        val initial =
            context.onClient {
                panels.forEach(WorldDisplay::close)
                panels.clear()
                val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
                val ui =
                    UiDefinition {
                        evaluations++
                        Spacer(Modifier.size(size.width, size.height).background(color.value))
                    }
                val display = ui.open(eye.add(0.0, 0.6, -5.0), size, style)
                panels.add(display)
                evaluations
            }
        context.waitTicks(3)
        context.onClient { color.value = ArgbColor(0xFF00FFFF.toInt()) }
        context.waitTicks(3)
        context.onClient {
            check(evaluations == initial) { "A hidden panel evaluated changed content before reentry." }
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            panels.single().moveTo(eye.add(0.0, 0.6, 5.0))
        }
        context.waitTicks(3)
        val image = ImageIO.read(context.takeScreenshot("strata-world-return", IntSize(640, 480)).toFile())
        check((160..220).any { y -> image.getRGB(320, y) and 0xE0E0E0 == 0x00E0E0 }) { "A returning panel did not show its latest content." }
    }
}

package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import javax.imageio.ImageIO
import kotlin.math.sqrt

/**
 * Exercises reentry with real world transforms, texture storage and pending UI state.
 */
internal object MinecraftWorldVisibilityGameTest {
    private val size = IntSize(24, 12)
    private val style = WorldDisplayStyle(yaw = Angle.FollowCamera, affectedByLight = false)

    /**
     * Borrows the display suite's panel list, camera pose and viewport. The caller releases every panel.
     */
    fun run(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        verifyHiddenUpdates(context, panels)
        verifyOverlaps(context, panels)
        verifyFacing(context, panels)
        verifyAngles(context, panels)
    }

    private fun verifyAngles(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        val fixed = WorldDisplayStyle(seeThrough = true, affectedByLight = false)
        val panel =
            context.onClient {
                panels.forEach(WorldDisplay::close)
                panels.clear()
                val player = checkNotNull(Minecraft.getInstance().player)
                player.yRot = 90f
                player.xRot = -60f
                val center = player.eyePosition.add(-2.5, 2.5 * sqrt(3.0), 0.0)
                val marker = UiDefinition { Spacer(Modifier.size(size.width, size.height).background(ArgbColor(0xFF00FFFF.toInt()))) }
                marker.open(center, size, fixed).also(panels::add)
            }

        fun area(
            name: String,
            orientation: WorldDisplayStyle,
        ): Int {
            context.onClient { panel.style = orientation }
            context.waitTicks(4)
            val image = ImageIO.read(context.takeScreenshot("strata-world-angle-$name", IntSize(640, 480)).toFile())
            var pixels = 0
            for (y in 200..280) {
                for (x in 280..360) {
                    if ((image.getRGB(x, y) and 0xE0E0E0) == 0x00E0E0) pixels++
                }
            }
            return pixels
        }

        val hidden = context.onClient { context.exchangeHudHidden(true) }
        try {
            // Looking west and up 60 degrees projects 0, cos(60), sin²(60) or all of the face.
            val edge = area("fixed", fixed)
            val yaw = area("yaw", fixed.copy(yaw = Angle.FollowCamera))
            val pitch = area("pitch", fixed.copy(pitch = Angle.FollowCamera))
            val both = area("both", fixed.copy(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera))
            check(500 < both && edge == 0 && yaw.toDouble() / both in 0.42..0.58 && pitch.toDouble() / both in 0.66..0.84) {
                "Unexpected projected areas for fixed=$edge, yaw=$yaw, pitch=$pitch, both=$both."
            }
        } finally {
            context.onClient {
                context.exchangeHudHidden(hidden)
                val player = checkNotNull(Minecraft.getInstance().player)
                player.yRot = 0f
                player.xRot = 0f
            }
        }
    }

    private fun verifyFacing(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        context.onClient {
            panels.forEach(WorldDisplay::close)
            panels.clear()
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            val fixed = WorldDisplayStyle(affectedByLight = false)
            for (through in listOf(false, true)) {
                val y = if (through) -0.4 else 0.4
                val front = UiDefinition { Spacer(Modifier.size(size.width, size.height).background(ArgbColor(0xFF00FFFF.toInt()))) }
                val back = UiDefinition { Spacer(Modifier.size(size.width, size.height).background(ArgbColor(0xFFFF00FF.toInt()))) }
                panels.add(front.open(eye.add(0.7, y, 4.0), size, fixed.copy(yaw = Angle.Fixed(180f), seeThrough = through)))
                panels.add(back.open(eye.add(-0.7, y, 4.0), size, fixed.copy(seeThrough = through)))
            }
        }
        context.waitTicks(3)
        val frame = ImageIO.read(context.takeScreenshot("strata-world-faces", IntSize(640, 480)).toFile())
        for (row in listOf(205, 274)) {
            check((frame.getRGB(260, row) and 0xE0E0E0) == 0x00E0E0) { "The front of a fixed panel disappeared." }
            check((frame.getRGB(380, row) and 0xE0E0E0) != 0xE000E0) { "A fixed panel was visible from behind." }
        }
    }

    private fun verifyHiddenUpdates(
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
            panels.single().style = style.copy(yaw = Angle.Fixed())
            panels.single().moveTo(eye.add(0.0, 0.6, 5.0))
        }
        context.waitTicks(3)
        context.onClient {
            check(evaluations == initial) { "A back-facing panel evaluated changed content before becoming visible." }
            panels.single().style = style
        }
        context.waitTicks(3)
        val image = ImageIO.read(context.takeScreenshot("strata-world-return", IntSize(640, 480)).toFile())
        check((image.getRGB(320, 199) and 0xE0E0E0) == 0x00E0E0) { "A returning panel did not show its latest content." }
    }

    private fun verifyOverlaps(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        context.onClient {
            panels.forEach(WorldDisplay::close)
            panels.clear()
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            val front = ArgbColor(0xFF00FFFF.toInt())
            val back = ArgbColor(0xFFFF00FF.toInt())

            fun add(
                center: Vec3,
                color: ArgbColor,
                through: Boolean,
            ) {
                val marker = UiDefinition { Spacer(Modifier.size(size.width, size.height).background(color)) }
                panels.add(marker.open(center, size, style.copy(seeThrough = through)))
            }

            // A native renderer may group submissions by texture in arbitrary map order.
            val top = eye.add(0.0, 0.6, 5.0)
            repeat(6) { add(top, back, false) }
            add(top, front, false)
            val bottom = eye.add(0.0, -0.6, 5.0)
            add(bottom, front, true)
            add(eye.add(0.0, -0.72, 6.0), back, true)
        }
        context.waitTicks(4)
        val frame = ImageIO.read(context.takeScreenshot("strata-world-overlap", IntSize(640, 480)).toFile())
        check((frame.getRGB(320, 199) and 0xE0E0E0) == 0x00E0E0) { "Equal-depth panels lost opening order." }
        check((frame.getRGB(320, 281) and 0xE0E0E0) == 0x00E0E0) { "A farther see-through panel covered a nearer one." }
    }
}

package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.component.Row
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
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.client.CloudStatus
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * Compares actual world pixels against the player camera while strafing in a flat test world.
 * With view bob disabled, the player-relative marker must remain centered as the fixed marker moves away.
 */
internal object MinecraftWorldDisplayGameTest {
    private val size = IntSize(24, 12)
    private val style = WorldDisplayStyle(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera, affectedByLight = false)

    /**
     * Borrows the surrounding session suite's viewport, restoring camera options and input on exit.
     */
    fun run(context: MinecraftCanvasTestContext) {
        val panels = mutableListOf<WorldDisplay>()
        val previous =
            context.onClient {
                val client = Minecraft.getInstance()
                val player = checkNotNull(client.player)
                Triple(player.yRot, player.xRot, client.options.bobView().get())
            }
        try {
            val label = context.onClient { openMarkers(panels) }
            context.waitTicks(4)
            val before = capture(context, "start")
            check(abs(before.first - 319.5) <= 1.0)
            context.onClient {
                val options = Minecraft.getInstance().options
                options.keyLeft.isDown = true
            }
            context.waitTicks(3)
            val moving = capture(context, "moving")
            context.onClient {
                val options = Minecraft.getInstance().options
                options.keyLeft.isDown = false
            }
            context.waitTicks(6)
            val stopped = capture(context, "stopped")
            check(5.0 < abs(moving.first - before.first)) { "Fixed marker did not move across the viewport: $before, $moving" }
            check(abs(moving.first - before.first) <= abs(stopped.first - before.first) + 1.0)
            listOf(before, moving, stopped).forEach { (_, follow) ->
                check(abs(follow - 319.5) <= 1.0) { "Player-relative marker drifted: $before, $moving, $stopped" }
            }
            verifyInterpolation(context, label)
            verifyRelocation(context, label)
            verifyReturnStrafe(context, stopped.first)
            verifyOcclusion(context, panels)
            context.onClient {
                label.close()
                check(runCatching { label.moveTo(Vec3.ZERO) }.exceptionOrNull() is IllegalStateException)
                check(runCatching { label.style }.exceptionOrNull() is IllegalStateException)
                check(runCatching { label.style = style }.exceptionOrNull() is IllegalStateException)
            }
            verifyEdgeFiltering(context, panels)
            MinecraftWorldVisibilityGameTest.run(context, panels)
            verifyCloudOcclusion(context, panels)
        } finally {
            context.onClient {
                val client = Minecraft.getInstance()
                client.options.keyLeft.isDown = false
                client.options.keyRight.isDown = false
                client.options.bobView().set(previous.third)
                client.player?.yRot = previous.first
                client.player?.xRot = previous.second
                panels.forEach(AutoCloseable::close)
            }
        }
    }

    private fun openMarkers(panels: MutableList<WorldDisplay>): WorldDisplay {
        val client = Minecraft.getInstance()
        val player = checkNotNull(client.player)
        client.options.bobView().set(false)
        player.yRot = 0f
        player.xRot = 0f
        val fixed = player.eyePosition.add(0.0, 0.6, 5.0)
        val offset = Vec3(0.0, player.eyeHeight - 0.6, 5.0)
        val sign = marker(0xFFFF00FF.toInt())
        val tooWide = runCatching { sign.open(position = fixed, viewport = IntSize(1_000_000, 1)) }
        check(tooWide.exceptionOrNull() is IllegalArgumentException) { "An oversize texture consumed its one-shot definition." }
        panels.add(sign.open(position = fixed, viewport = size, style = style))
        val ui = marker(0xFF00FFFF.toInt())
        val follow = ui.open(entity = player, viewport = size, offset = offset, style = style.copy(seeThrough = true))
        panels.add(follow)
        return follow
    }

    private fun verifyInterpolation(
        context: MinecraftCanvasTestContext,
        label: WorldDisplay,
    ) {
        val target = context.onClient { checkNotNull(Minecraft.getInstance().player).eyePosition.add(2.0, -0.6, 5.0) }
        context.onClient { label.moveTo(target, durationTicks = 20) }
        context.waitTicks(4)
        val early = capture(context, "move-early").second
        context.onClient {
            check(label.style == style.copy(seeThrough = true))
            label.style = label.style.copy(blocksPerPixel = 0.04f)
        }
        context.waitTicks(5)
        val middle = capture(context, "move-middle").second
        context.waitTicks(12)
        val end = capture(context, "move-end").second
        check(end + 10 < middle && middle + 10 < early && early < 310) {
            "Expected intermediate positions while detaching from the player: $early, $middle, $end"
        }
        context.onClient {
            check(label.style == style.copy(seeThrough = true, blocksPerPixel = 0.04f))
            label.moveTo(target)
        }
        context.waitTicks(2)
        val fixed = capture(context, "move-fixed").second
        check(abs(end - fixed) <= 1.0) { "Interpolated position missed the fixed target: $end, $fixed" }
    }

    private fun verifyRelocation(
        context: MinecraftCanvasTestContext,
        label: WorldDisplay,
    ) {
        context.onClient {
            val player = checkNotNull(Minecraft.getInstance().player)
            label.moveTo(player.eyePosition.add(1.0, -0.6, 5.0))
            val invalid = runCatching { label.moveTo(Vec3(Double.NaN, 0.0, 0.0)) }
            check(invalid.exceptionOrNull() is IllegalArgumentException)
        }
        context.waitTicks(2)
        val moved = capture(context, "moved").second
        check(moved < 280.0) { "Fixed position was lost after a rejected move: $moved" }
        context.onClient {
            val player = checkNotNull(Minecraft.getInstance().player)
            label.moveTo(player.eyePosition.add(2.0, -0.6, 5.0), durationTicks = 20)
            label.follow(player, Vec3(-1.0, player.eyeHeight - 0.6, 5.0))
        }
        context.waitTicks(2)
        val attached = capture(context, "attached").second
        check(360.0 < attached) { "The new entity offset did not take effect: $attached" }
        context.onClient {
            val player = checkNotNull(Minecraft.getInstance().player)
            label.follow(player, Vec3(0.0, player.eyeHeight - 0.6, 5.0))
        }
    }

    private fun verifyReturnStrafe(
        context: MinecraftCanvasTestContext,
        start: Double,
    ) {
        context.onClient {
            val options = Minecraft.getInstance().options
            options.keyRight.isDown = true
        }
        // Screenshot extraction may run between camera updates with its own partial tick.
        val samples =
            List(4) { index ->
                context.waitTicks(1)
                capture(context, "return-$index")
            }
        context.onClient {
            val options = Minecraft.getInstance().options
            options.keyRight.isDown = false
        }
        check(samples.last().first + 5.0 < start) { "Player did not strafe back: $samples" }
        check(samples.all { abs(it.second - 319.5) <= 1.0 }) { "Player-relative marker drifted on return: $samples" }
        context.waitTicks(6)
    }

    private fun verifyCloudOcclusion(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        val clouds =
            context.onClient {
                val options = Minecraft.getInstance().options
                options.cloudStatus().get()
            }
        val hidden = context.onClient { context.exchangeHudHidden(true) }
        try {
            context.onClient {
                panels.forEach(AutoCloseable::close)
                panels.clear()
                val client = Minecraft.getInstance()
                client.options.cloudStatus().set(CloudStatus.FANCY)
                val player = checkNotNull(client.player)
                player.xRot = -90f
                val sky = player.eyePosition.add(0.0, 5.0, 0.0)
                val through = style.copy(yaw = Angle.Fixed(180f), seeThrough = true, blocksPerPixel = 0.3f)
                panels.add(marker(0xFF000000.toInt()).open(sky, size, through))
            }
            context.waitTicks(6)
            val frame = ImageIO.read(context.takeScreenshot("strata-world-clouds", IntSize(640, 480)).toFile())
            for (y in 145..335 step 5) {
                for (x in 105..535 step 5) {
                    check((frame.getRGB(x, y) and 0xE0E0E0) == 0) { "Sky visible through opaque world display at ($x, $y)." }
                }
            }
        } finally {
            context.onClient {
                context.exchangeHudHidden(hidden)
                val options = Minecraft.getInstance().options
                options.cloudStatus().set(clouds)
            }
        }
    }

    private fun verifyEdgeFiltering(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        context.onClient {
            panels.forEach(AutoCloseable::close)
            panels.clear()
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            // Magnify an internal edge so a nearest-only sampler cannot produce intermediate values.
            for (through in listOf(false, true)) {
                val anchor = eye.add(0.0, if (through) -0.36 else 0.36, 2.0)
                val definition =
                    UiDefinition {
                        Row {
                            Spacer(Modifier.size(12, 12).background(ArgbColor(0xFF000000.toInt())))
                            Spacer(Modifier.size(12, 12).background(ArgbColor(-1)))
                        }
                    }
                panels.add(definition.open(anchor, size, style.copy(seeThrough = through, blocksPerPixel = 0.05f)))
            }
        }
        context.waitTicks(3)
        val frame = ImageIO.read(context.takeScreenshot("strata-world-filter", IntSize(640, 480)).toFile())
        for (y in listOf(180, 300)) {
            val ramp = (312..327).map { frame.getRGB(it, y) and 0xFF }
            val mixed = ramp.count { it in 30..205 }
            check(ramp.first() < 25 && 210 < ramp.last() && mixed in 1..4) { "Expected a narrow filtered world edge at y=$y: $ramp" }
        }
    }

    private fun verifyOcclusion(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        context.onClient {
            panels.forEach(AutoCloseable::close)
            panels.clear()
            val player = checkNotNull(Minecraft.getInstance().player)
            // All three markers sit under the flat world's opaque floor at equal depth.
            val origin = player.eyePosition.add(0.0, -3.25, 8.0)
            val through = style.copy(seeThrough = true)
            panels.add(marker(0xFFFF00FF.toInt()).open(origin.add(1.0, 0.0, 0.0), size, style))
            panels.add(marker(0xFF00FFFF.toInt()).open(origin, size, through))
            panels.add(marker(0xFF00FFFF.toInt()).open(origin.add(-1.0, 0.0, 0.0), size, through.copy(affectedByLight = true)))
        }
        context.waitTicks(4)
        val frame = ImageIO.read(context.takeScreenshot("strata-world-depth", IntSize(640, 480)).toFile())
        val centerX = frame.width / 2
        val centerY = frame.height / 2
        val band = (centerY until frame.height - 40).filter { y -> (frame.getRGB(centerX, y) and 0xE0E0E0) == 0x00E0E0 }
        check(4 < band.size) { "Opaque terrain hid the full-bright see-through marker." }
        val y = band[band.size / 2]
        val step = ((y - centerY) / 3.25).toInt()
        check((frame.getRGB(centerX - step, y) and 0xE0E0E0) != 0xE000E0) { "A depth-tested marker leaked through terrain." }
        val shaded = frame.getRGB(centerX + step, y) and 0xFF
        check(shaded < 100) { "The unlit underground marker stayed full-bright." }
        context.onClient {
            val (left, middle, right) = panels
            left.style = left.style.copy(seeThrough = true)
            middle.style = style
            right.style = right.style.copy(affectedByLight = false)
        }
        context.waitTicks(2)
        val updated = ImageIO.read(context.takeScreenshot("strata-world-restyled", IntSize(640, 480)).toFile())
        check((updated.getRGB(centerX - step, y) and 0xE0E0E0) == 0xE000E0) { "Enabling see-through did not reveal the panel." }
        check((updated.getRGB(centerX, y) and 0xE0E0E0) != 0x00E0E0) { "Disabling see-through did not hide the panel." }
        check((updated.getRGB(centerX + step, y) and 0xE0E0E0) == 0x00E0E0) { "Disabling light did not restore full brightness." }
    }

    private fun marker(color: Int): UiDefinition =
        UiDefinition {
            Spacer(Modifier.size(size.width, size.height).background(ArgbColor(color)))
        }

    private fun capture(
        context: MinecraftCanvasTestContext,
        name: String,
    ): Pair<Double, Double> {
        val frame = ImageIO.read(context.takeScreenshot("strata-world-$name", IntSize(640, 480)).toFile())
        return center(frame, 0xE000E0) to center(frame, 0x00E0E0)
    }

    private fun center(
        frame: BufferedImage,
        color: Int,
    ): Double {
        var left = frame.width
        var right = -1
        for (y in 80 until frame.height - 80) {
            for (x in 0 until frame.width) {
                // Full light still passes through the world's lightmap and fog.
                if ((frame.getRGB(x, y) and 0xE0E0E0) == color) {
                    left = minOf(x, left)
                    right = maxOf(x, right)
                }
            }
        }
        check(10 < right - left) { "Missing world marker ${color.toString(16)}" }
        return (left + right) / 2.0
    }
}

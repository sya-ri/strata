package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * Uses a moving armor stand's native name tag as an independent reference for a non-camera attachment.
 * A screenshot pass can interpolate the stand at a different time from the most recent camera update.
 */
internal object MinecraftWorldTrackingGameTest {
    private val viewport = IntSize(640, 480)

    /**
     * Borrows the lifetime suite's named stand and restores the camera before the removal checks.
     */
    fun run(
        context: MinecraftCanvasTestContext,
        world: MinecraftLoadedTestWorld,
        id: Int,
    ) {
        context.configureViewport(viewport, 1)
        val previous =
            context.onClient {
                val client = Minecraft.getInstance()
                val player = checkNotNull(client.player)
                val saved = Triple(player.yRot, player.xRot, client.options.bobView().get())
                player.yRot = 0f
                player.xRot = 0f
                client.options.bobView().set(false)
                saved
            }
        val hidden = context.onClient { context.exchangeHudHidden(false) }
        try {
            verifyMotion(context, world, id)
        } finally {
            context.onClient {
                val client = Minecraft.getInstance()
                client.player?.yRot = previous.first
                client.player?.xRot = previous.second
                client.options.bobView().set(previous.third)
                context.exchangeHudHidden(hidden)
            }
        }
    }

    private fun verifyMotion(
        context: MinecraftCanvasTestContext,
        world: MinecraftLoadedTestWorld,
        id: Int,
    ) {
        val marker =
            context.onClient {
                val entity = checkNotNull(Minecraft.getInstance().level?.getEntity(id))
                val style = WorldDisplayStyle(yaw = Angle.FollowCamera, affectedByLight = false)
                val ui = UiDefinition { Spacer(Modifier.size(20, 6).background(ArgbColor(0xFF00FFFF.toInt()))) }
                ui.open(entity, IntSize(20, 6), Vec3(0.0, 3.2, 0.0), style)
            }
        try {
            context.waitTicks(5)
            val start = capture(context, 0)
            world.computeOnServer { server ->
                val stand = checkNotNull(server.overworld().getEntity(id))
                stand.setPos(stand.x + 1.5, stand.y, stand.z)
            }
            var end = start
            repeat(8) { tick ->
                context.waitTicks(1)
                end = capture(context, tick + 1)
            }
            check(40.0 < abs(end - start)) { "The native tracking reference did not move across the screen." }
        } finally {
            context.onClient { marker.close() }
        }
    }

    private fun capture(
        context: MinecraftCanvasTestContext,
        tick: Int,
    ): Double {
        val image = ImageIO.read(context.takeScreenshot("strata-world-entity-$tick", viewport).toFile())
        val label = center(image) { (it and 0xE0E0E0) == 0x00E0E0 }
        val name = center(image) { 160 <= (it shr 16 and 255) && (it shr 8 and 255) < 136 && 170 <= (it and 255) }
        // The native font has a one-pixel side bearing in this viewport.
        check(abs(label - name) <= 2.0) { "World attachment drifted at tick $tick: panel=$label, native=$name." }
        return name
    }

    private inline fun center(
        image: BufferedImage,
        matches: (Int) -> Boolean,
    ): Double {
        var left = image.width
        var right = -1
        for (y in 64 until 225) {
            for (x in 40 until image.width - 40) {
                if (matches(image.getRGB(x, y))) {
                    left = minOf(left, x)
                    right = maxOf(right, x)
                }
            }
        }
        check(left <= right) { "A tracking marker was missing from the upper viewport." }
        return (left + right) * 0.5
    }
}

package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.size
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.ui.UiCloseReason
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiSession
import dev.s7a.strata.ui.UiSessionStatus
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.Vec3
import java.nio.file.Path

/**
 * Exercises entity removal and level exit on the disposable integrated server.
 * Observes the session status before touching a handle, since handle access can itself retire a stale panel.
 */
internal class MinecraftWorldLifetimeGameTest(
    private val context: MinecraftLoadedTestContext,
    private val output: Path,
) {
    private val size = IntSize(16, 16)
    private lateinit var fixed: WorldDisplay

    /**
     * Removes a real tracked entity and leaves its detached sibling open until the runner disconnects.
     */
    fun verifyRemoval(world: MinecraftLoadedTestWorld) {
        context.computeOnClient { MinecraftClientScreenAccess.setScreen(it, null) }
        context.waitFor { it.isPaused.not() }
        val id =
            world.computeOnServer { server ->
                val level = server.overworld()
                val player = server.playerList.players.single()
                val stand = ArmorStand(level, player.x, player.y, player.z + 5.0)
                stand.setNoGravity(true)
                stand.customName = Component.literal("Armor stand").withStyle(ChatFormatting.LIGHT_PURPLE)
                stand.isCustomNameVisible = true
                check(level.addFreshEntity(stand))
                stand.id
            }
        context.waitFor { it.level?.getEntity(id) != null }
        MinecraftWorldTrackingGameTest.run(createMinecraftCanvasTestContext(context, output), world, id)
        val attached =
            context.computeOnClient { client ->
                val entity = checkNotNull(client.level?.getEntity(id))
                val center = entity.position().add(0.0, 2.0, 0.0)
                fixed = definition().open(entity, size)
                fixed.moveTo(center)
                val panel = definition().open(center, size)
                panel.follow(entity, Vec3(0.0, 2.0, 0.0))
                panel
            }
        context.waitTicks(3)
        world.computeOnServer { checkNotNull(it.overworld().getEntity(id)).discard() }
        context.waitFor { it.level?.getEntity(id) == null }
        context.waitTicks(2)
        context.computeOnClient {
            verifyClosed(attached)
            check((fixed as UiSession).status is UiSessionStatus.Ready) { "A detached panel still belonged to the removed entity." }
        }
    }

    /**
     * Asserts automatic closure without relying on opening a replacement level or another world frame.
     */
    fun verifyExit() {
        context.waitFor { it.level == null }
        context.waitTicks(2)
        context.computeOnClient { verifyClosed(fixed) }
    }

    private fun definition(): UiDefinition = UiDefinition { Spacer(Modifier.size(size.width, size.height)) }

    private fun verifyClosed(panel: WorldDisplay) {
        val status = (panel as UiSession).status
        check(status == UiSessionStatus.Closed(UiCloseReason.WorldExited)) { "Unexpected panel status: $status" }
        check(runCatching { panel.style }.exceptionOrNull() is IllegalStateException)
        panel.close()
    }
}

package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.InputConstants
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.minecraft.fabric.FabricMinecraftScreen
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress
import net.minecraft.world.item.Items
import java.nio.file.Files
import java.nio.file.Path

/**
 * Optional real Paper connection using native custom payloads, native input callbacks, and vanilla container packets.
 * The complete ordinary client suite still runs; the supplied server must be an isolated exact-version acceptance instance.
 * Synthetic confirmed input here does not claim operating-system composition acceptance.
 */
internal object PaperRemoteGameTest {
    /**
     * Connects only when the runner explicitly supplies a server address and writes a fresh completion receipt.
     */
    fun run(context: MinecraftLoadedTestContext) {
        val address = System.getProperty("strata.paper.address") ?: return
        val run = requireNotNull(System.getProperty("strata.paper.run"))
        resizeMinecraftTestWindow(context, IntSize(352, 240))
        onClient(context) { minecraft ->
            minecraft.options.guiScale().set(1)
            minecraft.resizeGui()
            ConnectScreen.startConnecting(TitleScreen(), minecraft, ServerAddress.parseString(address), ServerData("Strata acceptance", address, ServerData.Type.OTHER), false, null)
        }
        context.waitFor { minecraft -> 176 <= minecraft.window.guiScaledWidth && 120 <= minecraft.window.guiScaledHeight }
        context.waitFor(timeoutTicks = 1200) { minecraft -> minecraft.player != null && MinecraftClientScreenAccess.currentScreen(minecraft) == null }
        context.waitTicks(40)
        verifyPaper(context, run)
        System.getProperty("strata.velocity.run")?.let { verifyProxy(context, it) }
        onClient(context) { minecraft ->
            val connection = checkNotNull(minecraft.connection).connection
            check(connection.isConnected) { "The remote client disconnected before the final screen closed." }
            (MinecraftClientScreenAccess.currentScreen(minecraft) as? FabricMinecraftScreen)?.onClose()
            minecraft.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE)
            check(connection.isConnected.not()) { "The remote transport survived the client disconnect." }
            MinecraftClientScreenAccess.setScreen(minecraft, TitleScreen())
        }
        context.waitTicks(5)
    }

    private fun verifyPaper(
        context: MinecraftLoadedTestContext,
        run: String,
    ) {
        onClient(context) { checkNotNull(it.connection).sendCommand("strata-verify") }
        await(context, Stage.Controls)
        capture(context, "controls")
        click(context, 12.0, 12.0, consumesPress = false)
        onClient(context) { minecraft ->
            val screen = requireNotNull(MinecraftClientScreenAccess.currentScreen(minecraft) as? FabricMinecraftScreen)
            "remote-日本語".codePoints().forEach { check(screen.charTyped(CharacterEvent(it))) }
        }
        click(context, 20.0, 38.0)
        click(context, 12.0, 62.0)
        await(context, Stage.Inventory)
        capture(context, "inventory")
        context.waitFor { minecraft ->
            minecraft.player
                ?.inventory
                ?.getItem(9)
                ?.count == 7
        }
        click(context, 16.0, 16.0)
        context.waitFor { minecraft ->
            val menu = minecraft.player?.containerMenu ?: return@waitFor false
            menu.carried.item === Items.DIRT && menu.carried.count == 7
        }
        context.waitTicks(5)
        click(context, 16.0, 16.0)
        await(context, Stage.Complete)
        val output = Path.of(requireNotNull(System.getProperty("strata.minecraftParityOutput")))
        Files.createDirectories(output)
        Files.writeString(output.resolve("paper-client.properties"), "runId=$run\nversion=${System.getProperty("strata.minecraftVersion")}\ncontrols=confirmed\ncustomExtension=confirmed\nslot=round-trip\n")
    }

    private fun verifyProxy(
        context: MinecraftLoadedTestContext,
        run: String,
    ) {
        onClient(context) { checkNotNull(it.connection).sendCommand("strata-proxy-verify") }
        await(context, Stage.ProxyControls)
        typeProxy(context, "proxy-日本語")
        context.waitFor(timeoutTicks = 1200) { it.player != null && MinecraftClientScreenAccess.currentScreen(it) == null }
        context.waitTicks(40)
        onClient(context) { checkNotNull(it.connection).sendCommand("strata-proxy-resume") }
        await(context, Stage.ProxyResumed)
        typeProxy(context, "resumed-日本語")
        await(context, Stage.ProxyComplete)
        verifyPaper(context, requireNotNull(System.getProperty("strata.paper.run")))
        val output = Path.of(requireNotNull(System.getProperty("strata.minecraftParityOutput")))
        Files.writeString(output.resolve("velocity-client.properties"), "runId=$run\ntext=confirmed\nbackendSwitch=confirmed\npaperAfterSwitch=confirmed\n")
    }

    private fun typeProxy(
        context: MinecraftLoadedTestContext,
        value: String,
    ) {
        click(context, 12.0, 12.0, consumesPress = false)
        onClient(context) { minecraft ->
            val screen = requireNotNull(MinecraftClientScreenAccess.currentScreen(minecraft) as? FabricMinecraftScreen)
            value.codePoints().forEach { check(screen.charTyped(CharacterEvent(it))) }
        }
        click(context, 20.0, 38.0)
    }

    private fun await(
        context: MinecraftLoadedTestContext,
        stage: Stage,
    ) {
        context.waitFor(timeoutTicks = if (stage == Stage.ProxyComplete && System.getProperty("strata.velocity.performance", "false").toBoolean()) 12_000 else 600) { minecraft ->
            val screen = MinecraftClientScreenAccess.currentScreen(minecraft)
            screen is FabricMinecraftScreen && Stage.decode(screen.title.string) == stage
        }
        context.waitTicks(3)
        onClient(context) { minecraft ->
            val screen = MinecraftClientScreenAccess.currentScreen(minecraft)
            check(screen is FabricMinecraftScreen && Stage.decode(screen.title.string) == stage) { "The $stage screen failed during presentation." }
        }
    }

    private fun click(
        context: MinecraftLoadedTestContext,
        x: Double,
        y: Double,
        consumesPress: Boolean = true,
    ) {
        onClient(context) { minecraft ->
            val screen = requireNotNull(MinecraftClientScreenAccess.currentScreen(minecraft) as? FabricMinecraftScreen)
            val event = MouseButtonEvent(x, y, MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0))
            check(screen.mouseClicked(event, false) == consumesPress) { "Unexpected consumption at ($x, $y) in ${screen.title.string}." }
            screen.mouseReleased(event)
        }
        context.waitTicks(2)
    }

    private fun capture(
        context: MinecraftLoadedTestContext,
        stage: String,
    ) {
        val output = Path.of(requireNotNull(System.getProperty("strata.minecraftParityOutput")))
        context.takeScreenshot("paper-$stage", output)
    }

    private fun onClient(
        context: MinecraftLoadedTestContext,
        action: (Minecraft) -> Unit,
    ) {
        context.runOnClient(action)
    }

    /**
     * Exact fixture captions are decoded at the native screen boundary before assertions inspect domain state.
     */
    private enum class Stage(
        private val caption: String,
    ) {
        Controls("Strata verification controls"),
        Inventory("Strata verification inventory"),
        Complete("Strata verification complete"),
        ProxyControls("Strata proxy controls"),
        ProxyResumed("Strata proxy resumed"),
        ProxyComplete("Strata proxy complete"),
        ;

        companion object {
            fun decode(caption: String): Stage? = entries.firstOrNull { it.caption == caption }
        }
    }
}

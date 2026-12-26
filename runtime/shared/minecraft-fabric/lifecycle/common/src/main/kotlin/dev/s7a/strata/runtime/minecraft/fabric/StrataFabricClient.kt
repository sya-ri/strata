package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.screen.ScreenOpenThreadException
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.ScreenPresenter
import dev.s7a.strata.spi.ScreenPresenterRegistration
import dev.s7a.strata.spi.ScreenPresenters
import dev.s7a.strata.spi.UiPresenters
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft

/**
 * Fabric client entrypoint that installs the process-wide Strata screen presenter.
 *
 * Fabric owns this entrypoint instance for the client runtime lifetime.
 * Initialization is client-thread confined by Fabric and rejects duplicate invocation without replacing the active presenter.
 */
@Suppress("unused") // Fabric constructs this entrypoint by the class name declared in each version's fabric.mod.json.
@OptIn(InternalStrataRuntimeApi::class)
public class StrataFabricClient : ClientModInitializer {
    private var uiRegistration: AutoCloseable? = null
    private var registration: ScreenPresenterRegistration? = null

    /**
     * Installs the Fabric presenter exactly once for this client runtime.
     *
     * @throws IllegalStateException when this entrypoint is invoked twice or another platform presenter is installed.
     */
    override fun onInitializeClient() {
        check(registration == null) { "The Strata Fabric client runtime is already initialized." }
        FabricRemoteTransport.initialize()
        FabricHud.initialize()
        initializeWorldDisplays()
        // Release world IME ownership before a native screen can enable its own editor.
        ScreenEvents.BEFORE_INIT.register { client, screen, _, _ ->
            if (FabricMinecraftScreenAccess.currentScreen(client) === screen) WorldInput.reset()
        }
        ClientPlayConnectionEvents.JOIN.register { handler, _, _ -> FabricRemoteScreens.joined(handler) }
        ClientPlayConnectionEvents.DISCONNECT.register { handler, client -> client.execute { FabricRemoteScreens.disconnected(handler) } }
        ClientLifecycleEvents.CLIENT_STOPPING.register { FabricRemoteScreens.shutdown() }
        ClientTickEvents.END_CLIENT_TICK.register {
            FabricUiInput.tick()
            FabricUiSessions.tick()
            FabricWorldDisplays.tick()
            FabricRemoteScreens.tick()
        }
        uiRegistration = UiPresenters.install { FabricUiSessions.open(it) }
        registration = ScreenPresenters.install(Presenter)
    }

    private object Presenter : ScreenPresenter {
        @Suppress("DEPRECATION")
        override fun present(definition: ScreenDefinition) {
            val minecraft = Minecraft.getInstance()
            if (minecraft.isSameThread.not()) throw ScreenOpenThreadException("UI opening requires the Minecraft client thread.")
            definition.asUiDefinition().open()
        }
    }
}

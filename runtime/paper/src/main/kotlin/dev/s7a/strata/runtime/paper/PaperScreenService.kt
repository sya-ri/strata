package dev.s7a.strata.runtime.paper

import dev.s7a.strata.runtime.remote.RemoteConnection
import dev.s7a.strata.runtime.remote.RemoteEndpoint
import dev.s7a.strata.runtime.remote.RemoteScreenService
import dev.s7a.strata.runtime.remote.RemoteScreenSession
import dev.s7a.strata.ui.UiDefinition
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.plugin.Plugin

/**
 * Binds the common host to Paper's authenticated plugin messaging and primary-thread lifetime.
 */
internal fun paperScreenService(
    plugin: Plugin,
    dispatchEvent: (Event) -> Unit = { plugin.server.pluginManager.callEvent(it) },
): RemoteScreenService<Player, Plugin> =
    RemoteScreenService(
        RemoteEndpoint.Server,
        { player, bytes -> player.sendPluginMessage(plugin, RemoteConnection.CHANNEL, bytes) },
        { failure -> plugin.logger.warning("Strata screen ended: ${failure.message}") },
        notify = { player, event -> dispatchEvent(paperUiEvent(player, event)) },
    )

/**
 * Runs the factory under the native player owner only after the client has negotiated and the plugin is available.
 * Recheck the same negotiation and any pending region retirement before transferring the one-shot definition.
 */
internal fun RemoteScreenService<Player, Plugin>.openPaperUiOrNull(
    owner: Plugin,
    player: Player,
    retired: () -> Boolean = { false },
    definition: () -> UiDefinition,
): RemoteScreenSession? {
    val negotiation = capabilities(player) ?: return null
    if (owner.isEnabled.not() || retired()) return null
    val candidate = definition()
    return if (owner.isEnabled && retired().not() && capabilities(player) === negotiation) openOrNull(owner, player, candidate) else null
}

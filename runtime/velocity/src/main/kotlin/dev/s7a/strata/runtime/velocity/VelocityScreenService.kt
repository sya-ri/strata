package dev.s7a.strata.runtime.velocity

import com.velocitypowered.api.proxy.Player
import com.velocitypowered.api.proxy.ProxyServer
import com.velocitypowered.api.proxy.ServerConnection
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.runtime.remote.RemoteCapabilities
import dev.s7a.strata.runtime.remote.RemoteConnection
import dev.s7a.strata.runtime.remote.RemoteEndpoint
import dev.s7a.strata.runtime.remote.RemoteFailure
import dev.s7a.strata.runtime.remote.RemotePacket
import dev.s7a.strata.runtime.remote.RemoteProtocolException
import dev.s7a.strata.runtime.remote.RemoteScreenService
import dev.s7a.strata.runtime.remote.RemoteScreenSession
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiSession
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Serializes Velocity declarations, state construction, and handlers on one dedicated UI thread.
 * API work is bounded independently of each player's bounded packet inbox; no action queue is silently coalesced.
 * Discovery and backend changes share one pending refresh per tracked player, with disconnection taking precedence.
 * Shutdown rejects new work, completes queued requests with their admission failure and releases the common host on its owner thread.
 * An operation admitted before shutdown may finish; later commands and host ticks cannot start.
 */
@Suppress("TooManyFunctions") // Keeps the worker, API queue, player lifetime, and terminal cleanup under one owner.
internal class VelocityScreenService(
    private val proxy: ProxyServer,
    private val report: (Throwable) -> Unit,
) {
    private val lock = Any()
    private val commands = ArrayBlockingQueue<Command<*>>(1024)
    private val executor = Executors.newSingleThreadScheduledExecutor { runnable -> Thread(runnable, "Strata Velocity UI").apply { isDaemon = true } }
    private val players = mutableMapOf<Player, ServerConnection?>()
    private val changes = mutableMapOf<Player, ConnectionChange>()
    private val terminated = CompletableFuture<Unit>()
    private var stopping = false
    private val owner = executor.submit<Thread> { Thread.currentThread() }.get()
    private val host =
        executor
            .submit<RemoteScreenService<Player, Any>> {
                RemoteScreenService(
                    RemoteEndpoint.Proxy,
                    { player, bytes ->
                        if (player.sendPluginMessage(CHANNEL, bytes).not()) throw RemoteProtocolException(RemoteFailure.Disconnected, "Proxy transport is unavailable.")
                    },
                    report,
                    { operation -> if (Thread.currentThread() === owner) operation() else enqueue(operation) },
                    { player, event -> proxy.eventManager.fire(velocityUiEvent(player, event)) },
                )
            }.get()
    private val ticker =
        executor.scheduleWithFixedDelay({
            drainConnectionChanges()
            for (index in 0 until 64) {
                val command = commands.poll() ?: break
                if (synchronized(lock) { stopping }) {
                    command.fail(RemoteProtocolException(RemoteFailure.OwnerClosed, "Velocity screens have stopped."))
                    return@scheduleWithFixedDelay
                }
                command.run()
            }
            drainConnectionChanges()
            if (synchronized(lock) { stopping.not() }) runCatching(host::tick).onFailure(report)
        }, 0, 50, TimeUnit.MILLISECONDS)

    /**
     * Records discovery even if it precedes the first backend's completed play connection.
     */
    fun discover(player: Player): CompletableFuture<Unit> = connectionChange(player, ConnectionEvent.Discovery)

    /**
     * Re-negotiates both routes after a backend switch and retires the previous native-container binding.
     * Velocity may discard plugin messages during the native transition, so its old sequence cannot be reused.
     */
    fun connected(player: Player): CompletableFuture<Unit> = connectionChange(player, ConnectionEvent.Connected)

    /**
     * Copies authenticated proxy-bound frames without executing declaration or handler code.
     */
    fun enqueue(
        player: Player,
        bytes: ByteArray,
    ) {
        host.enqueue(player, bytes)
    }

    /**
     * Releases all player references, queued fragments, and authoritative state after disconnect.
     */
    fun disconnect(player: Player): CompletableFuture<Unit> = connectionChange(player, ConnectionEvent.Disconnected)

    /**
     * Constructs the entire definition and its state on the UI owner thread.
     */
    @Suppress("DEPRECATION")
    fun open(
        owner: Any,
        player: Player,
        definition: () -> ScreenDefinition,
    ): CompletableFuture<RemoteScreenSession> =
        submit {
            requireOwner(owner)
            host.open(owner, player, definition())
        }

    /**
     * Creates a common UI and its state on the same owner thread as remote event callbacks.
     */
    fun openUi(
        owner: Any,
        player: Player,
        definition: () -> UiDefinition,
    ): CompletableFuture<UiSession> =
        submit {
            requireOwner(owner)
            host.open(owner, player, definition()).uiSession
        }

    /**
     * Defers definition construction until the worker has verified the owner and player negotiation.
     */
    fun openUiOrNull(
        owner: Any,
        player: Player,
        definition: () -> UiDefinition,
    ): CompletableFuture<UiSession?> =
        enqueue(rejected = { null }, operation = {
            val negotiation = readyCapabilities(player) ?: return@enqueue null
            if (proxy.pluginManager.fromInstance(owner).isEmpty) return@enqueue null
            val candidate = definition()
            if (proxy.pluginManager.fromInstance(owner).isEmpty || readyCapabilities(player) !== negotiation) return@enqueue null
            host.openOrNull(owner, player, candidate)?.uiSession
        })

    /**
     * Rejects a duplicate extension, an unloaded owner or unavailable worker without changing registrations.
     */
    fun tryRegister(
        owner: Any,
        type: ProjectionType,
    ): CompletableFuture<Boolean> =
        enqueue(rejected = { false }, operation = {
            proxy.pluginManager.fromInstance(owner).isPresent && host.tryRegister(owner, type)
        })

    /**
     * Returns an immutable successful negotiation snapshot, or null when unavailable.
     */
    fun capabilities(player: Player): CompletableFuture<RemoteCapabilities?> = submit { readyCapabilities(player) }

    /**
     * Applies a plugin's external event or asynchronous result to its owner-thread UI state.
     */
    fun <T> execute(
        owner: Any,
        operation: () -> T,
    ): CompletableFuture<T> =
        submit {
            requireOwner(owner)
            operation()
        }

    /**
     * Registers exact extension capabilities before subsequent player handshakes.
     */
    fun register(
        owner: Any,
        type: ProjectionType,
    ): CompletableFuture<Unit> =
        submit {
            requireOwner(owner)
            host.register(owner, type)
        }

    /**
     * Withdraws an owner's extensions and closes every screen retaining its handlers or required schemas.
     */
    fun release(owner: Any): CompletableFuture<Unit> =
        submit {
            requireOwner(owner)
            host.ownerDisabled(owner)
        }

    /**
     * Completes after terminal owner-thread cleanup; safe to call repeatedly from shutdown events.
     */
    fun close(): CompletableFuture<Unit> =
        synchronized(lock) {
            if (stopping) return@synchronized terminated
            stopping = true
            ticker.cancel(false)
            val pending = changes.values.toList()
            changes.clear()
            executor.execute {
                val result =
                    runCatching {
                        while (true) {
                            val command = commands.poll() ?: break
                            command.fail(RemoteProtocolException(RemoteFailure.OwnerClosed, "Velocity screens have stopped."))
                        }
                        host.close()
                    }
                synchronized(lock) { players.clear() }
                pending.forEach { val _ = result.fold(it.result::complete, it.result::completeExceptionally) }
                val _ = result.fold(terminated::complete, terminated::completeExceptionally)
                executor.shutdown()
            }
            terminated
        }

    // Lifecycle events must still retire the old inbox when consumers fill every API slot.
    private fun connectionChange(
        player: Player,
        event: ConnectionEvent,
    ): CompletableFuture<Unit> =
        synchronized(lock) {
            if (stopping) return terminated
            if (event == ConnectionEvent.Discovery) players.putIfAbsent(player, null)
            if (player !in players) return CompletableFuture.completedFuture(Unit)
            val change = changes.getOrPut(player, ::ConnectionChange)
            if (event == ConnectionEvent.Disconnected) change.disconnected = true
            change.result
        }

    private fun drainConnectionChanges() {
        val batch =
            synchronized(lock) {
                if (stopping || changes.isEmpty()) return
                changes.toMap().also { changes.clear() }
            }
        for ((player, change) in batch) {
            val _ =
                runCatching { refreshConnection(player, change.disconnected) }
                    .fold(change.result::complete, change.result::completeExceptionally)
        }
    }

    private fun refreshConnection(
        player: Player,
        disconnected: Boolean,
    ) {
        if (disconnected || player.isActive.not()) {
            synchronized(lock) { players.remove(player) }
            host.disconnect(player)
            return
        }
        val previous =
            synchronized(lock) {
                // A notification may have been queued while the preceding batch retired this player.
                if (player !in players) return
                players[player]
            }
        val backend = player.currentServer.orElse(null)
        if (previous != null && previous !== backend) {
            host.containerChanged(player)
            synchronized(lock) { players[player] = null }
        }
        if (backend == null) return
        if (previous !== backend) {
            host.join(player)
            host.enqueue(player, RemotePacket.encode(RemotePacket.Discovery))
            synchronized(lock) { players[player] = backend }
        }
        if (backend.sendPluginMessage(CHANNEL, RemotePacket.encode(RemotePacket.Discovery)).not()) {
            throw RemoteProtocolException(RemoteFailure.Disconnected, "Backend discovery could not be delivered.")
        }
    }

    private fun readyCapabilities(player: Player): RemoteCapabilities? {
        val backend =
            synchronized(lock) {
                if (stopping || changes[player]?.disconnected == true) return null
                players[player]
            } ?: return null
        return if (player.isActive && player.currentServer.orElse(null) === backend) host.capabilities(player) else null
    }

    private enum class ConnectionEvent {
        Discovery,
        Connected,
        Disconnected,
    }

    private class ConnectionChange {
        var disconnected = false
        val result = CompletableFuture<Unit>()
    }

    private fun requireOwner(owner: Any) {
        require(proxy.pluginManager.fromInstance(owner).isPresent) { "The screen owner must be a loaded Velocity plugin instance." }
    }

    private fun <T> submit(operation: () -> T): CompletableFuture<T> = runCatching { enqueue(operation) }.getOrElse { CompletableFuture.failedFuture(it) }

    private fun <T> enqueue(
        operation: () -> T,
        rejected: (() -> T)? = null,
    ): CompletableFuture<T> =
        synchronized(lock) {
            val command = Command(operation, rejected)
            val failure =
                when {
                    stopping -> RemoteProtocolException(RemoteFailure.OwnerClosed, "Velocity screens have stopped.")
                    commands.offer(command).not() -> RemoteProtocolException(RemoteFailure.ResourceLimit, "Velocity UI request queue is full.")
                    else -> return@synchronized command.result
                }
            if (rejected == null) throw failure
            command.fail(failure)
            command.result
        }

    /**
     * Owns one queued callback only until execution or terminal rejection.
     */
    private class Command<T>(
        private val operation: () -> T,
        private val rejected: (() -> T)?,
    ) {
        val result = CompletableFuture<T>()

        fun run() {
            if (result.isCancelled) return
            val _ = runCatching(operation).fold(result::complete, result::completeExceptionally)
        }

        fun fail(failure: Throwable) {
            if (rejected == null) result.completeExceptionally(failure) else result.complete(rejected())
        }
    }

    /**
     * Native channel identity shared by registration and authenticated message routing.
     */
    companion object {
        val CHANNEL: MinecraftChannelIdentifier = MinecraftChannelIdentifier.from(RemoteConnection.CHANNEL)
    }
}

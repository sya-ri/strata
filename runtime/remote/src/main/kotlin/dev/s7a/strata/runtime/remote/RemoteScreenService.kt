@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.remote

import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.runtime.spi.RuntimeUiControl
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.RuntimeExecutionOwner
import dev.s7a.strata.ui.UiCategory
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiDefinitionPayload
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.ui.UiRejection
import dev.s7a.strata.ui.UiSessionStatus
import java.nio.charset.CharacterCodingException
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns authenticated player transports and declarations under one adapter execution owner.
 * Network callbacks only enqueue bounded bytes; handlers never run in messaging callbacks.
 * Closing permanently rejects new players, schemas, and definitions before notifying listeners.
 */
@Suppress("TooManyFunctions") // Keeps the owner, player, transport, and screen lifetime in one service.
public class RemoteScreenService<Player : Any, Owner : Any>(
    private val endpoint: RemoteEndpoint,
    private val send: (Player, ByteArray) -> Unit,
    private val report: (Throwable) -> Unit,
    private val dispatchClose: (() -> Unit) -> Unit = { it() },
    private val notify: (Player, RemoteLifecycleEvent<Owner>) -> Unit = { _, _ -> },
) : AutoCloseable {
    private val owner = RuntimeExecutionOwner.current()
    private val types = RemoteRegistry().also(RemoteBuiltins::register).types
    private val peers = ConcurrentHashMap<Player, Peer<Owner>>()
    private val extensions = mutableMapOf<ProjectionType, Owner>()

    // An admitted opening can be queued or suspended inside a replacement listener before it owns a session.
    private val pendingOwners = mutableMapOf<RemoteScreenSession, Owner>()
    private var nextSession = 1L
    private var closed = false
    private var dispatching = false
    private var dispatchDepth = 0
    private var transitionCount = 0
    private val transitions = ArrayDeque<() -> Unit>()

    /**
     * Creates a fresh protocol endpoint for a joined player.
     */
    public fun join(player: Player) {
        checkOpen()
        transition {
            retirePeer(player)
            if (closed || peers.containsKey(player)) return@transition
            val address = RemoteAddress(endpoint)
            val stream = RemotePacketStream(address) { bytes -> send(player, bytes) }
            val connection = RemoteConnection(types + extensions.keys, RemotePacket.limits, stream::send)
            peers[player] = Peer(address, stream, connection) { event -> emit(player, event) }
        }
    }

    /**
     * Copies inbound authenticated payloads without executing server-owned behavior.
     */
    public fun enqueue(
        player: Player,
        bytes: ByteArray,
    ) {
        peers[player]?.inbox?.offer(bytes)
    }

    /**
     * Returns the successful capability handshake for one current player connection.
     */
    public fun capabilities(player: Player): RemoteCapabilities? {
        checkOwner()
        return peers[player]?.connection?.capabilities
    }

    /**
     * Admits one exact plugin-owned schema for subsequent connections.
     */
    public fun register(
        owner: Owner,
        type: ProjectionType,
    ) {
        checkOpen()
        require(tryRegister(owner, type)) { "A remote schema is already registered: $type." }
    }

    /**
     * Registers a schema for future connections without replacing an existing owner.
     * Returns false on another execution owner, after shutdown or for a duplicate schema.
     */
    public fun tryRegister(
        owner: Owner,
        type: ProjectionType,
    ): Boolean {
        if (RuntimeExecutionOwner.current() != this.owner || closed) return false
        if (type in types || type in extensions) return false
        extensions[type] = owner
        return true
    }

    /**
     * Consumes the definition and opens a screen only after successful peer negotiation.
     * Pending openings close without evaluating content if replacement listeners retire the connection or owner, or open another screen.
     * Preparation failures terminate admitted handles before propagating.
     */
    public fun open(
        owner: Owner,
        player: Player,
        definition: UiDefinition,
    ): RemoteScreenSession {
        checkOpen()
        admitTransition()
        requireRemoteCapacity(nextSession < Long.MAX_VALUE, "Remote screen identity space is exhausted.")
        return openTransferred(owner, player, definition.transfer(), preflightTitle = false)
    }

    /**
     * Returns null before transfer on a wrong execution owner, missing negotiation, shutdown, exhausted admission budget or unavailable definition.
     * Once accepted, [RemoteScreenSession.status] reports negotiation, title and declaration failures.
     * Listener and application failures keep the service's ordinary reporting contract.
     */
    public fun openOrNull(
        owner: Owner,
        player: Player,
        definition: UiDefinition,
    ): RemoteScreenSession? {
        if (RuntimeExecutionOwner.current() != this.owner || closed) return null
        if (peers[player]?.connection?.capabilities == null || nextSession == Long.MAX_VALUE || canTransition().not()) return null
        val content = definition.transferOrNull() ?: return null
        admitTransition()
        return openTransferred(owner, player, content, preflightTitle = true)
    }

    private fun openTransferred(
        owner: Owner,
        player: Player,
        content: UiDefinitionPayload,
        preflightTitle: Boolean,
    ): RemoteScreenSession {
        val settings = RemoteUiSettings(content.presentation, content.category, content.inputPolicy, content.visibility, content.hudOrder)
        val handle = RemoteScreenSession(nextSession++, settings)
        val peer = peers[player]
        val capabilities = peer?.connection?.capabilities
        if (peer == null || capabilities == null) {
            closeUnopened(player, owner, handle, settings.category, RemoteFailure.UnsupportedProtocol)
            return handle
        }
        handle.bind {
            dispatchClose {
                transition {
                    if (peer.sessions[handle.identity]?.handle === handle) {
                        peer.closeSession(handle.identity, RemoteFailure.OwnerClosed)
                    } else if (handle.status !is RemoteSessionStatus.Closed) {
                        closeUnopened(player, owner, handle, settings.category, RemoteFailure.OwnerClosed)
                    }
                }
            }
        }
        pendingOwners[handle] = owner
        transition(admitted = true) {
            val session =
                runCatching {
                    if (handle.status is RemoteSessionStatus.Closed) return@runCatching null
                    val title = if (preflightTitle) checkedTitle(player, owner, handle, content, capabilities.limits) ?: return@runCatching null else null
                    val rejected = openingFailure(player, peer, handle, settings.presentation, capabilities.limits)
                    if (handle.status is RemoteSessionStatus.Closed) return@runCatching null
                    if (rejected != null) {
                        closeUnopened(player, owner, handle, settings.category, rejected)
                        return@runCatching null
                    }
                    val runtime = RemoteComponentRuntime()
                    RemoteServerSession(handle.identity, title ?: RemoteTextCodec.encode(content.title), capabilities.types.intersect(types + extensions.keys), capabilities.limits, peer::send, content.pausesGame, eventSession = handle.uiSession, controller = handle.controls, settings = settings) {
                        runtime.evaluate(content.content)
                    }
                }.also { pendingOwners.remove(handle) }.getOrElse { failure ->
                    if (handle.status is RemoteSessionStatus.Closed) throw failure
                    failUnopened(player, owner, handle, settings.category, failure)
                } ?: return@transition
            peer.sessions[handle.identity] = Active(owner, handle, session, settings.presentation, settings.category)
            handle.bindControls { request -> applyControl(player, peer, handle, request) }
            runSession(session, session::tick)
            peer.refresh()
        }
        return handle
    }

    private fun openingFailure(
        player: Player,
        peer: Peer<Owner>,
        handle: RemoteScreenSession,
        presentation: UiPresentation,
        limits: RemoteLimits,
    ): RemoteFailure? {
        fun retired(): RemoteFailure? =
            when {
                peers[player] !== peer -> RemoteFailure.Disconnected
                handle !in pendingOwners -> RemoteFailure.OwnerDisabled
                else -> null
            }
        retired()?.let { return it }
        if (presentation == UiPresentation.Hud) return if (limits.hudSessions <= peer.hudCount()) RemoteFailure.ResourceLimit else null
        if (peer.sessions.values.any { it.presentation == UiPresentation.Screen && handle.identity < it.handle.identity }) return RemoteFailure.Replaced
        peer.closeForeground(RemoteFailure.Replaced)
        // Closing the old screen can run a listener that fills this foreground or retires its owner.
        return retired() ?: RemoteFailure.Replaced.takeIf { peer.sessions.values.any { it.presentation == UiPresentation.Screen } }
    }

    private fun checkedTitle(
        player: Player,
        owner: Owner,
        handle: RemoteScreenSession,
        content: UiDefinitionPayload,
        limits: RemoteLimits,
    ): ProjectionValue? =
        runCatching {
            RemoteTextCodec.encode(content.title).also { RemoteValueCodec(limits).encode(it) }
        }.getOrElse { failure ->
            val reason =
                when (failure) {
                    is RemoteProtocolException -> failure.reason
                    is CharacterCodingException -> RemoteFailure.InvalidMessage
                    else -> failUnopened(player, owner, handle, content.category, failure)
                }
            closeUnopened(player, owner, handle, content.category, reason)
            null
        }

    /**
     * Processes a bounded number of frames, then commits state and flushes bounded output for each player.
     */
    public fun tick() {
        checkOwner()
        val now = System.nanoTime() / 1_000_000
        peers.entries.toList().forEach { (player, peer) ->
            runCatching { tick(peer, now) }.onFailure { failure ->
                peers.remove(player, peer)
                val reason = (failure as? RemoteProtocolException)?.reason ?: RemoteFailure.InvalidMessage
                runCatching { peer.close(reason) }.onFailure(report)
                report(failure)
            }
        }
    }

    /**
     * Ends every screen owned by a plugin before that plugin can be unloaded.
     * Rejected transition admission preserves registrations so a later retry can retire dependent screens.
     */
    public fun ownerDisabled(owner: Owner) {
        checkOwner()
        admitTransition()
        pendingOwners.entries.removeAll { it.value === owner }
        val removed = extensions.filterValues { it === owner }.keys.toSet()
        removed.forEach(extensions::remove)
        transition(admitted = true) {
            val failures =
                peers.values.flatMap { peer ->
                    peer.sessions.values.toList().filter { it.owner === owner || it.session.requiredTypes.any { type -> type in removed } }.mapNotNull { active ->
                        runCatching { peer.closeSession(active.handle.identity, RemoteFailure.OwnerDisabled) }.exceptionOrNull()
                    }
                }
            failures.forEach(report)
        }
    }

    /**
     * Removes all queues and state belonging to one disconnected player.
     */
    public fun disconnect(player: Player) {
        transition { retirePeer(player) }
    }

    private fun retirePeer(player: Player) {
        val peer = peers.remove(player) ?: return
        runCatching { peer.close(RemoteFailure.Disconnected) }.onFailure(report)
    }

    /**
     * Invalidates the current screen generation when Minecraft replaces or closes its native container.
     * Subsequent messages still carry the retired session identity and cannot target a replacement screen.
     */
    public fun containerChanged(player: Player) {
        transition {
            peers[player]?.let { peer ->
                val failures =
                    peer.sessions.values.toList().filter { it.presentation == UiPresentation.Screen || it.session.usesNativeSlots }.mapNotNull { active ->
                        runCatching { peer.closeSession(active.handle.identity, RemoteFailure.ContainerChanged) }.exceptionOrNull()
                    }
                failures.forEach(report)
            }
        }
    }

    /**
     * Ends admission before releasing peers and notifying terminal listeners; repeated close has no effect.
     */
    override fun close() {
        transition {
            if (closed) return@transition
            closed = true
            val remaining = peers.values.toList()
            peers.clear()
            extensions.clear()
            val failures = remaining.mapNotNull { runCatching { it.close(RemoteFailure.OwnerClosed) }.exceptionOrNull() }
            failures.forEach(report)
        }
    }

    /**
     * Commits a request only while its connection and session still own it after replacement listeners return.
     */
    private fun applyControl(
        player: Player,
        peer: Peer<Owner>,
        handle: RemoteScreenSession,
        request: RuntimeUiControl,
    ) {
        if (peers[player] !== peer) return
        val active = peer.sessions[handle.identity] ?: return
        val limits = checkNotNull(peer.connection.capabilities).limits
        if (request.presentation == UiPresentation.Hud && limits.hudSessions <= peer.hudCount(handle.identity)) {
            handle.controls.rejected(request.sequence, UiRejection.Capacity)
            return
        }
        if (request.presentation == UiPresentation.Screen) peer.closeForeground(RemoteFailure.Replaced, handle.identity)
        if (peers[player] !== peer || peer.sessions[handle.identity] !== active) return
        if (request.presentation == UiPresentation.Screen && peer.sessions.values.any { it.presentation == UiPresentation.Screen && it.handle.identity != handle.identity }) {
            peer.closeSession(handle.identity, RemoteFailure.Replaced)
            return
        }
        active.presentation = request.presentation
        active.session.applyControl(request)
    }

    private fun tick(
        peer: Peer<Owner>,
        now: Long,
    ) {
        receivePackets(peer, now)
        if (peer.discovered) {
            peer.stream.drain(now) { bytes ->
                peer.connection.receive(bytes, now)?.let { receive(peer, it) }
                peer.connection.capabilities?.let { peer.stream.limitTo(it.limits) }
            }
        }

        peer.sessions.values
            .toList()
            .forEach { active ->
                if (peer.sessions[active.handle.identity] === active) runSession(active.session, active.session::tick)
            }
        peer.refresh()
        if (peer.discovered) {
            peer.connection.tick(now)
            peer.connection.flush()
        }
    }

    /**
     * Drains bounded authenticated ingress on the service owner before ordered delivery and session work.
     * All accepted packets use the tick's captured [now]; protocol failures propagate to peer cleanup.
     */
    private fun receivePackets(
        peer: Peer<Owner>,
        now: Long,
    ) {
        if (peer.inbox.failed) throw RemoteProtocolException(RemoteFailure.ResourceLimit, "Remote receive queue is full.")
        for (index in 0 until 64) {
            val bytes = peer.inbox.poll() ?: break
            RemotePacketAdmission.decode(bytes).use { packet ->
                when (packet.kind) {
                    RemotePacketAdmission.Kind.Discovery -> {
                        if (peer.discovered.not()) {
                            peer.discovered = true
                            peer.connection.start()
                        }
                    }

                    RemotePacketAdmission.Kind.Frame -> {
                        if (packet.address == peer.address && peer.discovered) {
                            peer.stream.offer(packet, now)
                        }
                    }
                }
            }
        }
    }

    /**
     * Expected declaration failures are already visible in both terminal handles and the peer close.
     * Keep reporting handler errors, malformed input, and failures of the terminal cleanup itself.
     */
    private fun runSession(
        session: RemoteServerSession,
        operation: () -> Unit,
    ) {
        runCatching(operation).onFailure { failure ->
            val reason = (failure as? RemoteProtocolException)?.reason
            val rejected = reason == RemoteFailure.ResourceLimit || reason == RemoteFailure.UnsupportedType || reason == RemoteFailure.TimedOut
            if (rejected.not() || (session.status is RemoteSessionStatus.Closed).not() || failure.suppressed.isNotEmpty()) report(failure)
        }
    }

    private fun receive(
        peer: Peer<Owner>,
        message: RemoteMessage,
    ) {
        val active = peer.sessions[message.session] ?: return
        when (message) {
            is RemoteMessage.Applied, is RemoteMessage.ControlApplied, is RemoteMessage.ControlRequest, is RemoteMessage.Action -> {
                dispatch { runSession(active.session) { active.session.receive(message) } }
            }

            is RemoteMessage.Resynchronize -> {
                runSession(active.session, active.session::resynchronize)
            }

            is RemoteMessage.Close -> {
                peer.closeSession(active.handle.identity, message.reason, false)
            }

            else -> {
                throw RemoteProtocolException(RemoteFailure.InvalidMessage, "Unexpected server-bound message.")
            }
        }
        peer.refresh()
    }

    /**
     * Releases an admitted opening that failed before session installation, preserving its primary failure.
     */
    private fun failUnopened(
        player: Player,
        owner: Owner,
        handle: RemoteScreenSession,
        category: UiCategory?,
        failure: Throwable,
    ): Nothing {
        val reason = (failure as? RemoteProtocolException)?.reason ?: RemoteFailure.HandlerFailed
        runCatching { closeUnopened(player, owner, handle, category, reason) }.onFailure { cleanup ->
            if (cleanup !== failure && failure.suppressed.none { it === cleanup }) failure.addSuppressed(cleanup)
        }
        throw failure
    }

    private fun closeUnopened(
        player: Player,
        owner: Owner,
        handle: RemoteScreenSession,
        category: UiCategory?,
        reason: RemoteFailure,
    ) {
        handle.update(RemoteSessionStatus.Closed(reason))
        emit(player, RemoteLifecycleEvent.Closed(owner, handle.identity, handle.uiSession, null, category, reason.uiReason))
    }

    private fun emit(
        player: Player,
        event: RemoteLifecycleEvent<Owner>,
    ) {
        val operation = {
            runCatching { notify(player, event) }.onFailure(report)
            Unit
        }
        if (dispatching) operation() else dispatch(operation)
    }

    private fun checkOwner() {
        check(RuntimeExecutionOwner.current() == owner) { "Remote service belongs to another execution owner." }
    }

    private fun checkOpen() {
        checkOwner()
        check(closed.not()) { "Remote service is closed." }
    }

    private fun canTransition(): Boolean = dispatchDepth == 0 || transitionCount < 64

    private fun admitTransition() {
        requireRemoteCapacity(canTransition(), "Too many UI transitions in one event.")
        if (dispatchDepth != 0) transitionCount++
    }

    private fun transition(
        admitted: Boolean = false,
        operation: () -> Unit,
    ) {
        checkOwner()
        if (admitted.not()) admitTransition()
        if (dispatching) {
            transitions.addLast(operation)
        } else {
            operation()
        }
    }

    private fun dispatch(operation: () -> Unit) {
        check(dispatching.not()) { "Remote action dispatch cannot reenter." }
        if (dispatchDepth++ == 0) transitionCount = 0
        dispatching = true
        var failure = runCatching(operation).exceptionOrNull()
        dispatching = false
        try {
            // An error reporter may throw. Already admitted closes and pending handoffs must still drain.
            while (transitions.isNotEmpty()) {
                val error = runCatching(transitions.removeFirst()).exceptionOrNull() ?: continue
                val reported = runCatching { report(error) }.exceptionOrNull()
                val primary = failure
                if (primary == null) {
                    failure = reported
                } else if (reported != null && reported !== primary) {
                    primary.addSuppressed(reported)
                }
            }
        } finally {
            dispatchDepth--
        }
        failure?.let { throw it }
    }

    /**
     * Compatibility entry sharing the common definition and session path.
     */
    @Suppress("DEPRECATION")
    public fun open(
        owner: Owner,
        player: Player,
        definition: ScreenDefinition,
    ): RemoteScreenSession {
        checkOpen()
        return open(owner, player, definition.asUiDefinition())
    }

    /**
     * Authenticated transport with one ordinary screen and a bounded set of HUDs.
     */
    private class Peer<Owner>(
        val address: RemoteAddress,
        val stream: RemotePacketStream,
        val connection: RemoteConnection,
        private val notify: (RemoteLifecycleEvent<Owner>) -> Unit,
    ) {
        private var ready = false
        var discovered = false
        val inbox = RemoteFrameInbox()
        val sessions = linkedMapOf<Long, Active<Owner>>()

        fun send(message: RemoteMessage) {
            if (message is RemoteMessage.Snapshot || message is RemoteMessage.Update) {
                // The projecting session has installed its candidate count before sending.
                val limits = checkNotNull(connection.capabilities).limits
                val total = sessions.values.sumOf { it.session.nodeCount.toLong() }
                requireRemoteCapacity(total <= limits.treeNodes, "Connection node budget exceeded.")
                connection.enqueue(message)
                if (message is RemoteMessage.Snapshot) sessions[message.session]?.announced = true
            } else if (message is RemoteMessage.Close && sessions[message.session]?.announced == false) {
                // No snapshot was ever queued for this identity. Its advisory close cannot evict unrelated transfers.
                try {
                    connection.enqueue(message)
                } catch (failure: RemoteProtocolException) {
                    if (failure.reason != RemoteFailure.ResourceLimit) throw failure
                }
            } else {
                connection.send(message)
            }
        }

        fun hudCount(except: Long? = null): Int = sessions.values.count { it.handle.identity != except && it.presentation == UiPresentation.Hud }

        fun refresh() {
            if (ready.not()) {
                connection.capabilities?.let {
                    ready = true
                    notify(RemoteLifecycleEvent.Ready(it.toUiCapabilities()))
                }
            }
            sessions.values.toList().forEach { active ->
                active.handle.update(active.session.status)
                val status = active.session.status
                val applied = active.handle.uiSession.presentation
                val previous = active.notifiedPresentation
                if (applied != null && previous != applied) {
                    active.notifiedPresentation = applied
                    active.handle.controls.transaction {
                        if (previous == null) {
                            notify(RemoteLifecycleEvent.Opened(active.owner, active.handle.identity, active.handle.uiSession, applied, active.category))
                        } else {
                            notify(RemoteLifecycleEvent.PresentationChanged(active.owner, active.handle.identity, active.handle.uiSession, previous, applied, active.category))
                        }
                    }
                }
                if (active.handle.uiSession.status is UiSessionStatus.Ready) {
                    applied?.let { active.presentation = it }
                }
                if (status is RemoteSessionStatus.Closed && sessions.remove(active.handle.identity) != null) {
                    closed(active, status.reason)
                }
            }
        }

        private fun closed(
            active: Active<Owner>,
            reason: RemoteFailure,
        ) {
            notify(RemoteLifecycleEvent.Closed(active.owner, active.handle.identity, active.handle.uiSession, active.handle.uiSession.presentation, active.category, reason.uiReason))
        }

        fun closeForeground(
            reason: RemoteFailure,
            except: Long? = null,
        ) {
            sessions.values
                .toList()
                .filter { it.presentation == UiPresentation.Screen && it.handle.identity != except }
                .forEach { closeSession(it.handle.identity, reason) }
        }

        fun closeSession(
            identity: Long,
            reason: RemoteFailure,
            notify: Boolean = true,
        ) {
            val active = sessions.remove(identity) ?: return
            val finished = active.session.status as? RemoteSessionStatus.Closed
            if (finished != null) {
                // A failed session has already queued its own Close before releasing the controller.
                active.handle.update(finished)
                closed(active, finished.reason)
                return
            }
            active.handle.update(RemoteSessionStatus.Closed(reason))
            try {
                connection.discardSession(identity)
                active.session.close(reason, notify)
            } finally {
                active.handle.update(active.session.status)
                closed(active, reason)
            }
        }

        fun close(reason: RemoteFailure) {
            discovered = false
            var failure: Throwable? = null
            try {
                sessions.keys.toList().forEach { identity ->
                    runCatching { closeSession(identity, reason, false) }.exceptionOrNull()?.let { caught ->
                        val primary = failure
                        if (primary == null) {
                            failure = caught
                        } else if (primary !== caught) {
                            primary.addSuppressed(caught)
                        }
                    }
                }
            } finally {
                inbox.close()
                stream.close()
                connection.close()
                if (ready) {
                    ready = false
                    notify(RemoteLifecycleEvent.Disconnected(reason.uiReason))
                }
            }
            failure?.let { throw it }
        }
    }

    /**
     * Plugin ownership released with its public handle and retained server tree.
     */
    private data class Active<Owner>(
        val owner: Owner,
        val handle: RemoteScreenSession,
        val session: RemoteServerSession,
        var presentation: UiPresentation,
        val category: UiCategory?,
        var notifiedPresentation: UiPresentation? = null,
        var announced: Boolean = false,
    )
}

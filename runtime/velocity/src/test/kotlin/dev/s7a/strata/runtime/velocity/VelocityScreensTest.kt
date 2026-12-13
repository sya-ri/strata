@file:Suppress("DEPRECATION") // Exercises compatibility entry points and proxy routing.

package dev.s7a.strata.runtime.velocity

import com.velocitypowered.api.event.Continuation
import com.velocitypowered.api.event.EventManager
import com.velocitypowered.api.event.EventTask
import com.velocitypowered.api.event.connection.DisconnectEvent
import com.velocitypowered.api.event.connection.PluginMessageEvent
import com.velocitypowered.api.event.player.ServerPostConnectEvent
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent
import com.velocitypowered.api.plugin.PluginContainer
import com.velocitypowered.api.plugin.PluginManager
import com.velocitypowered.api.proxy.Player
import com.velocitypowered.api.proxy.ProxyServer
import com.velocitypowered.api.proxy.ServerConnection
import com.velocitypowered.api.proxy.messages.ChannelRegistrar
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.projection.ProjectionInputCodec
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.remote.RemoteAddress
import dev.s7a.strata.runtime.remote.RemoteBuiltins
import dev.s7a.strata.runtime.remote.RemoteConnection
import dev.s7a.strata.runtime.remote.RemoteEndpoint
import dev.s7a.strata.runtime.remote.RemoteFailure
import dev.s7a.strata.runtime.remote.RemoteMessage
import dev.s7a.strata.runtime.remote.RemotePacket
import dev.s7a.strata.runtime.remote.RemoteProtocolException
import dev.s7a.strata.runtime.remote.RemoteRegistry
import dev.s7a.strata.runtime.remote.RemoteSessionStatus
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.velocity.Strata
import dev.s7a.strata.velocity.event.StrataClientReadyEvent
import dev.s7a.strata.velocity.event.StrataUiClosedEvent
import dev.s7a.strata.velocity.event.StrataUiOpenedEvent
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.lang.reflect.Proxy
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals

/**
 * Runs the actual Velocity plugin API, worker, routing, and common protocol against authenticated API doubles.
 */
internal class VelocityScreensTest {
    @Test
    fun publicApiOpensHudAndEventsCanQueueSessionWork() {
        Harness().use { fixture ->
            fixture.negotiate()
            assertTrue(fixture.events.poll(5, TimeUnit.SECONDS) is StrataClientReadyEvent)
            val handle = Strata.open(fixture.owner, fixture.player) { UiDefinition(presentation = UiPresentation.Hud) { Spacer() } }.get(5, TimeUnit.SECONDS)
            val snapshot = fixture.nextMessage() as RemoteMessage.Snapshot
            assertTrue(fixture.events.isEmpty())
            fixture.acknowledge(snapshot)
            val opened = fixture.events.poll(5, TimeUnit.SECONDS) as StrataUiOpenedEvent
            assertEquals(handle, opened.session)
            assertEquals(UiPresentation.Hud, opened.presentation)
            Strata.execute(fixture.owner) { opened.session.close() }.get(5, TimeUnit.SECONDS)
            val closed = fixture.events.poll(5, TimeUnit.SECONDS) as StrataUiClosedEvent
            assertEquals(opened.identity, closed.identity)
            assertEquals(opened.ownerPlugin, closed.ownerPlugin)
        }
    }

    @Test
    fun optionalOpeningsCheckThePluginAndNegotiationAndPreserveFactoryFailures() {
        Harness().use { fixture ->
            val type = ProjectionType(ResourceId("example", "optional"))
            assertTrue(Strata.tryRegister(fixture.owner, type).get(5, TimeUnit.SECONDS))
            assertFalse(Strata.tryRegister(fixture.owner, type).get(5, TimeUnit.SECONDS))
            assertNull(Strata.openOrNull(fixture.owner, fixture.player) { error("Missing connection.") }.get(5, TimeUnit.SECONDS))
            fixture.negotiate()
            assertNull(Strata.openOrNull(Any(), fixture.player) { error("Unknown plugin.") }.get(5, TimeUnit.SECONDS))
            val failure = RemoteProtocolException(RemoteFailure.ResourceLimit, "Consumer failure.")
            val rejected = Strata.openOrNull(fixture.owner, fixture.player) { throw failure }
            assertSame(failure, assertThrows(ExecutionException::class.java) { rejected.get(5, TimeUnit.SECONDS) }.cause)
            val valid = Strata.openOrNull(fixture.owner, fixture.player) { UiDefinition { Spacer() } }.get(5, TimeUnit.SECONDS)
            val snapshot = fixture.nextMessage() as RemoteMessage.Snapshot
            fixture.acknowledge(snapshot)
            assertTrue(fixture.events.poll(5, TimeUnit.SECONDS) is StrataClientReadyEvent)
            val opened = fixture.events.poll(5, TimeUnit.SECONDS) as StrataUiOpenedEvent
            assertSame(checkNotNull(valid), opened.session)
        }
    }

    @Test
    fun disconnectDuringAnOptionalFactoryDoesNotTransferOrEvaluateItsResult() {
        Harness().use { fixture ->
            fixture.negotiate()
            val evaluations = AtomicInteger()
            val disconnected = AtomicReference<CompletableFuture<Unit>>()
            val candidate =
                UiDefinition {
                    evaluations.incrementAndGet()
                    Spacer()
                }
            val opening =
                Strata.openOrNull(fixture.owner, fixture.player) {
                    val task = fixture.plugin.disconnected(DisconnectEvent(fixture.player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN))
                    disconnected.set(fixture.completion(task))
                    candidate
                }
            assertNull(opening.get(5, TimeUnit.SECONDS))
            assertEquals(0, evaluations.get())
            checkNotNull(disconnected.get()).get(5, TimeUnit.SECONDS)
            assertNull(VelocityScreens.capabilities(fixture.player).get(5, TimeUnit.SECONDS))
            fixture.negotiate()
            checkNotNull(Strata.openOrNull(fixture.owner, fixture.player) { candidate }.get(5, TimeUnit.SECONDS))
            assertTrue(fixture.nextMessage() is RemoteMessage.Snapshot)
            assertEquals(1, evaluations.get())
        }
    }

    @Test
    fun boundsPendingApiWorkAndCompletesRequestsWhenShuttingDown() {
        Harness().use { fixture ->
            val entered = CountDownLatch(1)
            val proceed = CountDownLatch(1)
            val calls = AtomicInteger()
            val current =
                VelocityScreens.execute(fixture.owner) {
                    entered.countDown()
                    check(proceed.await(5, TimeUnit.SECONDS))
                }
            check(entered.await(5, TimeUnit.SECONDS))
            val pending =
                try {
                    val queued = Strata.openOrNull(fixture.owner, fixture.player) { error("Discarded factory.") }
                    List(1024) { VelocityScreens.execute(fixture.owner) { calls.incrementAndGet() } }.also { requests ->
                        val failure = assertThrows(ExecutionException::class.java) { requests.last().get(5, TimeUnit.SECONDS) }
                        assertEquals(RemoteFailure.ResourceLimit, (failure.cause as RemoteProtocolException).reason)
                        val full = Strata.openOrNull(fixture.owner, fixture.player) { error("Full queue.") }
                        assertNull(full.get(5, TimeUnit.SECONDS))
                        assertFalse(Strata.tryRegister(fixture.owner, BuiltinProjection.PointerPress.type).get(5, TimeUnit.SECONDS))
                        fixture.beginShutdown()
                        proceed.countDown()
                        assertNull(queued.get(5, TimeUnit.SECONDS))
                    }
                } finally {
                    proceed.countDown()
                }
            fixture.close()
            assertNull(Strata.openOrNull(fixture.owner, fixture.player) { error("Stopped worker.") }.get(5, TimeUnit.SECONDS))
            current.get(5, TimeUnit.SECONDS)
            assertEquals(0, calls.get())
            pending.dropLast(1).forEach { request ->
                val failure = assertThrows(ExecutionException::class.java) { request.get(5, TimeUnit.SECONDS) }
                assertEquals(RemoteFailure.OwnerClosed, (failure.cause as RemoteProtocolException).reason)
            }
        }
    }

    @Test
    fun aFullApiQueueCannotKeepADisconnectedScreenAlive() {
        verifySaturatedConnectionChange(RemoteFailure.Disconnected) { fixture ->
            fixture.plugin.disconnected(DisconnectEvent(fixture.player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN))
        }
    }

    @Test
    fun disconnectRetiresDiscoveryThatIsStillWaitingForTheWorker() {
        Harness().use { fixture ->
            val disconnect =
                fixture.withWorkerPaused {
                    fixture.send(RemotePacket.encode(RemotePacket.Discovery))
                    fixture.completion(fixture.plugin.disconnected(DisconnectEvent(fixture.player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN)))
                }
            disconnect.get(5, TimeUnit.SECONDS)
            assertNull(VelocityScreens.capabilities(fixture.player).get(5, TimeUnit.SECONDS))
            assertTrue(fixture.backendMessages.isEmpty())
            assertTrue(fixture.outgoing.isEmpty())
        }
    }

    @Test
    fun firstDiscoveryAndBackendReadinessSurviveAFullConsumerQueue() {
        Harness().use { fixture ->
            fixture.currentBackend.set(null)
            val queued =
                fixture.withWorkerPaused {
                    List(1024) { index -> VelocityScreens.execute(fixture.owner) { index } }.also {
                        fixture.send(RemotePacket.encode(RemotePacket.Discovery))
                    }
                }
            queued.forEachIndexed { index, future -> assertEquals(index, future.get(5, TimeUnit.SECONDS)) }
            assertTrue(fixture.outgoing.isEmpty())
            assertTrue(fixture.backendMessages.isEmpty())
            fixture.currentBackend.set(fixture.backend)
            fixture.completion(fixture.plugin.connected(ServerPostConnectEvent(fixture.player, null))).get(5, TimeUnit.SECONDS)
            fixture.negotiate(discover = false)
            assertEquals(RemotePacket.Discovery, RemotePacket.decode(fixture.backendMessages.single()))
        }
    }

    @Test
    fun inactivePlayersLoseOptionalAdmissionBeforeTheDisconnectCallback() {
        Harness().use { fixture ->
            fixture.negotiate()
            fixture.active.set(false)
            assertNull(VelocityScreens.capabilities(fixture.player).get(5, TimeUnit.SECONDS))
            assertNull(Strata.openOrNull(fixture.owner, fixture.player) { error("Inactive player.") }.get(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun aFullApiQueueCannotDispatchClicksToThePreviousBackend() {
        verifySaturatedConnectionChange(RemoteFailure.ContainerChanged) { fixture ->
            fixture.currentBackend.set(fixture.replacementBackend())
            fixture.plugin.connected(ServerPostConnectEvent(fixture.player, null))
        }
    }

    private fun verifySaturatedConnectionChange(
        reason: RemoteFailure,
        change: (Harness) -> EventTask?,
    ) {
        Harness().use { fixture ->
            fixture.negotiate()
            val clicks = AtomicInteger()
            val handle =
                VelocityScreens
                    .open(fixture.owner, fixture.player) {
                        ScreenDefinition("Before") { Spacer(Modifier.onActivate { clicks.incrementAndGet() }) }
                    }.get(5, TimeUnit.SECONDS)
            val snapshot = fixture.nextMessage() as RemoteMessage.Snapshot
            fixture.backendMessages.clear()
            val (opening, queued, events) =
                fixture.withWorkerPaused {
                    val opening = Strata.openOrNull(fixture.owner, fixture.player) { error("Stale connection.") }
                    val queued = List(1023) { index -> VelocityScreens.execute(fixture.owner) { index } }
                    fixture.activate(snapshot)
                    val first = fixture.completion(fixture.plugin.connected(ServerPostConnectEvent(fixture.player, null)))
                    Triple(opening, queued, listOf(first, fixture.completion(change(fixture))))
                }
            events.forEach { it.get(5, TimeUnit.SECONDS) }
            assertNull(opening.get(5, TimeUnit.SECONDS))
            assertEquals(RemoteSessionStatus.Closed(reason), handle.status)
            assertEquals(0, clicks.get())
            assertEquals(if (reason == RemoteFailure.Disconnected) 0 else 1, fixture.backendMessages.size)
            queued.forEachIndexed { index, future -> assertEquals(index, future.get(5, TimeUnit.SECONDS)) }
            assertNull(VelocityScreens.capabilities(fixture.player).get(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun shutdownDiscardsPendingInputBeforeTickingTheHost() {
        Harness().use { fixture ->
            fixture.negotiate()
            val calls = AtomicInteger()
            val handle =
                VelocityScreens
                    .open(fixture.owner, fixture.player) {
                        ScreenDefinition("Shutdown") { Spacer(Modifier.onActivate { calls.incrementAndGet() }) }
                    }.get(5, TimeUnit.SECONDS)
            val snapshot = fixture.nextMessage() as RemoteMessage.Snapshot
            val entered = CountDownLatch(1)
            val proceed = CountDownLatch(1)
            val current =
                VelocityScreens.execute(fixture.owner) {
                    entered.countDown()
                    check(proceed.await(5, TimeUnit.SECONDS))
                }
            check(entered.await(5, TimeUnit.SECONDS))
            fixture.backendMessages.clear()
            val pending =
                try {
                    fixture.activate(snapshot)
                    fixture.currentBackend.set(fixture.replacementBackend())
                    val connection = fixture.completion(fixture.plugin.connected(ServerPostConnectEvent(fixture.player, null)))
                    fixture.beginShutdown()
                    connection
                } finally {
                    proceed.countDown()
                }
            fixture.close()
            pending.get(5, TimeUnit.SECONDS)
            assertTrue(fixture.backendMessages.isEmpty())
            current.get(5, TimeUnit.SECONDS)
            assertEquals(0, calls.get())
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.OwnerClosed), handle.status)
        }
    }

    @Test
    fun sparseAndBoundedCommandBurstsPreserveOrderFailuresAndCancellation() {
        Harness().use { fixture ->
            listOf(0, 1, 7, 8, 63, 64, 65).forEach { count ->
                val entered = CountDownLatch(1)
                val proceed = CountDownLatch(1)
                val calls = mutableListOf<Int>()
                val failure = IllegalStateException("command")
                val blocker =
                    VelocityScreens.execute(fixture.owner) {
                        entered.countDown()
                        check(proceed.await(5, TimeUnit.SECONDS))
                    }
                check(entered.await(5, TimeUnit.SECONDS))
                val requests =
                    try {
                        List(count) { index ->
                            VelocityScreens.execute(fixture.owner) {
                                calls.add(index)
                                if (index == 1) throw failure
                            }
                        }.also { if (2 < it.size) assertTrue(it[2].cancel(false)) }
                    } finally {
                        proceed.countDown()
                    }
                blocker.get(5, TimeUnit.SECONDS)
                requests.forEachIndexed { index, request ->
                    when (index) {
                        1 -> assertSame(failure, assertThrows(ExecutionException::class.java) { request.get(5, TimeUnit.SECONDS) }.cause)
                        2 -> assertTrue(request.isCancelled)
                        else -> request.get(5, TimeUnit.SECONDS)
                    }
                }
                VelocityScreens
                    .execute(fixture.owner) {
                        assertEquals((0 until count).filter { it != 2 }, calls)
                    }.get(5, TimeUnit.SECONDS)
            }
        }
    }

    @Test
    fun constructsStateAndRunsActionsOnOneOwnedThread() {
        Harness().use { fixture ->
            fixture.negotiate()
            val createdOn = AtomicReference<Thread>()
            val calls = AtomicInteger()
            val handle =
                VelocityScreens
                    .open(fixture.owner, fixture.player) {
                        createdOn.set(Thread.currentThread())
                        val field = TextFieldState("before")
                        ScreenDefinition("Proxy") {
                            Spacer(
                                Modifier.onActivate {
                                    assertEquals(expected = createdOn.get(), actual = Thread.currentThread())
                                    field.value = "after"
                                    calls.incrementAndGet()
                                },
                            )
                        }
                    }.get(5, TimeUnit.SECONDS)
            assertNotSame(Thread.currentThread(), createdOn.get())
            val snapshot = fixture.nextMessage() as RemoteMessage.Snapshot
            fixture.activate(snapshot)
            assertTrue(fixture.nextMessage() is RemoteMessage.Acknowledgement)
            fixture.activate(snapshot)
            assertTrue(fixture.nextMessage() is RemoteMessage.Acknowledgement)
            assertEquals(1, calls.get())
            handle.close()
            assertTrue(fixture.nextMessage() is RemoteMessage.Close)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.OwnerClosed), handle.status)
        }
    }

    @Test
    fun backendReplacementRenegotiatesAfterLostFramesAndRejectsRetiredActions() {
        Harness().use { fixture ->
            val previous = fixture.negotiate()
            val calls = AtomicInteger()
            val handle =
                VelocityScreens
                    .open(fixture.owner, fixture.player) {
                        ScreenDefinition("Before switch") { Spacer(Modifier.onActivate { calls.incrementAndGet() }) }
                    }.get(5, TimeUnit.SECONDS)
            val snapshot = fixture.nextMessage() as RemoteMessage.Snapshot
            fixture.dropOutgoingFrame()
            fixture.currentBackend.set(fixture.replacementBackend())
            fixture.backendMessages.clear()
            fixture.plugin.connected(ServerPostConnectEvent(fixture.player, null))
            val discovery = checkNotNull(fixture.backendMessages.poll(5, TimeUnit.SECONDS))
            assertEquals(RemotePacket.Discovery, RemotePacket.decode(discovery))
            fixture.activate(snapshot)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.ContainerChanged), handle.status)
            assertEquals(0, calls.get())
            assertEquals(null, VelocityScreens.capabilities(fixture.player).get(5, TimeUnit.SECONDS))
            assertNotEquals(previous, fixture.negotiate(discover = false))
            VelocityScreens
                .open(fixture.owner, fixture.player) {
                    ScreenDefinition("After switch") { Spacer(Modifier.onActivate { calls.incrementAndGet() }) }
                }.get(5, TimeUnit.SECONDS)
            fixture.activate(fixture.nextMessage() as RemoteMessage.Snapshot)
            assertTrue(fixture.nextMessage() is RemoteMessage.Acknowledgement)
            assertEquals(1, calls.get())
        }
    }

    @Test
    fun refusesBackendProxyImpersonationAndNeverForwardsProxyActions() {
        Harness().use { fixture ->
            val serverFrame = RemotePacket.encode(RemotePacket.Frame(RemoteAddress(RemoteEndpoint.Server), 1, ByteArray(17)))
            val proxyFrame = RemotePacket.encode(RemotePacket.Frame(RemoteAddress(RemoteEndpoint.Proxy), 1, ByteArray(17)))

            fun fromBackend(bytes: ByteArray): PluginMessageEvent = PluginMessageEvent(fixture.backend, fixture.player, VelocityScreenService.CHANNEL, bytes).also { fixture.plugin.message(it) }
            assertFalse(fromBackend(serverFrame).result.isAllowed)
            assertTrue(fixture.outgoing.poll(5, TimeUnit.SECONDS)?.contentEquals(serverFrame) == true)
            assertFalse(fromBackend(proxyFrame).result.isAllowed)
            assertFalse(fromBackend(RemotePacket.encode(RemotePacket.Discovery)).result.isAllowed)
            assertFalse(fixture.send(proxyFrame).result.isAllowed)
            assertFalse(fixture.send(serverFrame).result.isAllowed)
            assertTrue(fixture.backendMessages.poll(5, TimeUnit.SECONDS)?.contentEquals(serverFrame) == true)
            fixture.currentBackend.set(null)
            assertFalse(fromBackend(serverFrame).result.isAllowed)
        }
    }

    @Test
    fun ownerReleaseAndShutdownDropAuthoritativeReferences() {
        Harness().use { fixture ->
            fixture.negotiate()
            val first = VelocityScreens.open(fixture.owner, fixture.player) { ScreenDefinition("Owner") { Spacer() } }.get(5, TimeUnit.SECONDS)
            fixture.nextMessage()
            VelocityScreens.release(fixture.owner).get(5, TimeUnit.SECONDS)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.OwnerDisabled), first.status)
            fixture.nextMessage()
            val second = VelocityScreens.open(fixture.owner, fixture.player) { ScreenDefinition("Shutdown") { Spacer() } }.get(5, TimeUnit.SECONDS)
            fixture.nextMessage()
            fixture.close()
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.OwnerClosed), second.status)
        }
    }

    @Test
    fun commandAfterEmptyObservationWaitsForTheNextOwnedTick() {
        VelocityDrainFixture(VelocityDrainWorkload.Idle, instrumentProbes = true).use { fixture ->
            val observed = fixture.onOwner { fixture.lateArrival() }
            assertEquals(listOf(0L, 1L, 7L, 8L), observed)
        }
    }

    /**
     * Owns one native-channel double and drains real worker output through the client codec.
     */
    @Suppress("StringLiteralComparison") // Dispatches Java reflection method names at the test-double boundary.
    internal class Harness : AutoCloseable {
        val owner = Any()
        val outgoing = LinkedBlockingQueue<ByteArray>()
        val backendMessages = LinkedBlockingQueue<ByteArray>()
        val currentBackend = AtomicReference<ServerConnection?>()
        val active = AtomicBoolean(true)
        val player: Player =
            proxy(Player::class.java) { name, arguments ->
                when (name) {
                    "isActive" -> active.get()
                    "getCurrentServer" -> Optional.ofNullable(currentBackend.get())
                    "sendPluginMessage" -> outgoing.offer(arguments[1] as ByteArray)
                    else -> error("Unexpected player API: $name")
                }
            }
        val backend: ServerConnection = replacementBackend()

        /**
         * Creates one independently authenticated backend route for switch controls.
         */
        fun replacementBackend(): ServerConnection =
            proxy(ServerConnection::class.java) { name, arguments ->
                when (name) {
                    "getPlayer" -> player
                    "sendPluginMessage" -> backendMessages.offer(arguments[1] as ByteArray)
                    else -> error("Unexpected backend API: $name")
                }
            }

        private val container = proxy(PluginContainer::class.java) { _, _ -> error("No plugin-container access expected.") }
        private val plugins =
            proxy(PluginManager::class.java) { name, arguments ->
                check(name == "fromInstance")
                if (arguments[0] === owner) Optional.of(container) else Optional.empty<PluginContainer>()
            }
        private val registrar =
            proxy(ChannelRegistrar::class.java) { name, _ ->
                check(name in setOf("register", "unregister"))
                null
            }
        val events = LinkedBlockingQueue<Any>()
        private val eventManager =
            proxy(EventManager::class.java) { name, arguments ->
                check(name == "fire")
                val event = checkNotNull(arguments[0])
                events.add(event)
                CompletableFuture.completedFuture(event)
            }
        private val server =
            proxy(ProxyServer::class.java) { name, _ ->
                when (name) {
                    "getPluginManager" -> plugins
                    "getChannelRegistrar" -> registrar
                    "getEventManager" -> eventManager
                    else -> error("Unexpected proxy API: $name")
                }
            }
        val plugin = StrataVelocityPlugin(server, LoggerFactory.getLogger(VelocityScreensTest::class.java))
        private var address: RemoteAddress? = null
        private var sequence = 1L
        private var client = createClient()
        private var closed = false
        private var shutdown: CompletableFuture<Unit>? = null

        init {
            currentBackend.set(backend)
            plugin.initialize(ProxyInitializeEvent())
        }

        /**
         * Holds one owner command until the caller has enqueued the concurrent events under test.
         */
        fun <T> withWorkerPaused(enqueue: () -> T): T {
            val entered = CountDownLatch(1)
            val proceed = CountDownLatch(1)
            val blocker =
                VelocityScreens.execute(owner) {
                    entered.countDown()
                    check(proceed.await(5, TimeUnit.SECONDS))
                }
            return try {
                check(entered.await(5, TimeUnit.SECONDS))
                enqueue()
            } finally {
                proceed.countDown()
                blocker.get(5, TimeUnit.SECONDS)
            }
        }

        /**
         * Routes a current client packet through the actual plugin message adapter.
         */
        fun send(bytes: ByteArray): PluginMessageEvent = PluginMessageEvent(player, backend, VelocityScreenService.CHANNEL, bytes).also { plugin.message(it) }

        /**
         * Completes actual discovery and greeting exchange on the coordinator-owned test client.
         */
        fun negotiate(discover: Boolean = true): RemoteAddress {
            if (discover) assertFalse(send(RemotePacket.encode(RemotePacket.Discovery)).result.isAllowed)
            client.close()
            client = createClient()
            sequence = 1L
            val greeting = RemotePacket.decode(checkNotNull(outgoing.poll(5, TimeUnit.SECONDS))) as RemotePacket.Frame
            address = greeting.address
            assertEquals(RemoteEndpoint.Proxy, greeting.address.endpoint)
            assertEquals(null, client.receive(greeting.bytes, 0))
            client.flush()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (System.nanoTime() < deadline) {
                if (VelocityScreens.capabilities(player).get(5, TimeUnit.SECONDS) != null) return greeting.address
            }
            error("Proxy negotiation did not complete.")
        }

        /**
         * Retires one client sequence without sending it, simulating a lost transition packet.
         */
        fun dropOutgoingFrame() {
            sequence++
        }

        private fun createClient(): RemoteConnection =
            RemoteConnection(RemoteRegistry().also(RemoteBuiltins::register).types, RemotePacket.limits) {
                send(RemotePacket.encode(RemotePacket.Frame(checkNotNull(address), sequence++, it)))
            }

        /**
         * Decodes the next complete worker message on the test client owner, failing on missing output.
         */
        fun nextMessage(): RemoteMessage {
            while (true) {
                val packet = RemotePacket.decode(checkNotNull(outgoing.poll(5, TimeUnit.SECONDS)) { "Missing proxy output." }) as RemotePacket.Frame
                client.receive(packet.bytes, 0)?.let { return it }
            }
        }

        /**
         * Acknowledges the snapshot control sequence through the actual client codec.
         */
        @OptIn(InternalStrataRuntimeApi::class)
        fun acknowledge(snapshot: RemoteMessage.Snapshot) {
            client.send(RemoteMessage.ControlApplied(snapshot.session, checkNotNull(snapshot.control).sequence))
            client.flush()
        }

        /**
         * Sends the snapshot pointer action with its authenticated current binding.
         */
        fun activate(snapshot: RemoteMessage.Snapshot) {
            val press =
                snapshot.tree.nodes.values
                    .flatMap { it.modifiers }
                    .single { it.type == BuiltinProjection.PointerPress.type }
            val endpoint = ((press.value as ProjectionValue.Sequence).values[1] as ProjectionValue.Integer).value
            client.send(RemoteMessage.Action(snapshot.session, 1, endpoint, press.type, ProjectionInputCodec.pointer(PointerEvent.Press(IntOffset.Zero, PointerButton.Primary), IntOffset.Zero)))
            client.flush()
        }

        /**
         * Requests shutdown without waiting for the current owner-thread action to finish.
         */
        fun beginShutdown(): CompletableFuture<Unit> {
            shutdown?.let { return it }
            return completion(plugin.shutdown(ProxyShutdownEvent())).also { shutdown = it }
        }

        /**
         * Tracks the event continuation that Velocity would await on the coordinator.
         */
        fun completion(task: EventTask?): CompletableFuture<Unit> {
            val completion = CompletableFuture<Unit>()
            task?.execute(
                object : Continuation {
                    override fun resume() {
                        completion.complete(Unit)
                    }

                    override fun resumeWithException(exception: Throwable) {
                        completion.completeExceptionally(exception)
                    }
                },
            ) ?: completion.complete(Unit)
            return completion
        }

        override fun close() {
            if (closed) return
            closed = true
            client.use { beginShutdown().get(5, TimeUnit.SECONDS) }
        }

        private fun <T> proxy(
            type: Class<T>,
            invoke: (String, Array<out Any?>) -> Any?,
        ): T =
            type.cast(
                Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, arguments ->
                    when (method.name) {
                        "hashCode" -> System.identityHashCode(proxy)
                        "equals" -> proxy === arguments?.get(0)
                        "toString" -> type.simpleName
                        else -> invoke(method.name, arguments ?: emptyArray())
                    }
                },
            )
    }
}

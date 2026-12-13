package dev.s7a.strata.runtime.remote

import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Verifies negotiation, queue limits, and failure cleanup without a game transport.
 */
internal class RemoteConnectionTest {
    @Test
    fun terminalSessionReleasesQueuedAndPartiallyDeliveredMessagesWithoutBreakingTheConnection() {
        val frames = ArrayDeque<ByteArray>()
        val bounds = RemoteLimits(frameBytes = 256, reconstructionMillis = 60_000)
        val sender = RemoteConnection(emptySet(), bounds, frames::addLast)
        val receiver = RemoteConnection(emptySet(), bounds, send = { sender.receive(it, 0) })
        receiver.start()
        receiver.flush()
        sender.flush()
        while (frames.isNotEmpty()) receiver.receive(frames.removeFirst(), 0)
        sender.send(RemoteMessage.Action(1, 1, 1, BuiltinProjection.PointerPress.type, ProjectionValue.Text("x".repeat(4000))))
        sender.flush(1)
        assertNull(receiver.receive(frames.removeFirst(), 1))
        sender.send(RemoteMessage.Action(1, 2, 1, BuiltinProjection.PointerPress.type, ProjectionValue.Absent))
        sender.send(RemoteMessage.Close(1, RemoteFailure.Replaced))
        sender.send(RemoteMessage.Close(2, RemoteFailure.OwnerClosed))
        sender.flush(100)
        val messages = frames.mapNotNull { receiver.receive(it, 2) }
        assertEquals(listOf(RemoteMessage.Close(1, RemoteFailure.Replaced), RemoteMessage.Close(2, RemoteFailure.OwnerClosed)), messages)
        sender.close()
        receiver.close()
    }

    @Test
    @OptIn(InternalStrataRuntimeApi::class)
    fun failedDeclarationAdmissionPublishesNoFragmentsAndReturnsItsByteBudget() {
        val frames = ArrayDeque<ByteArray>()
        val bounds = RemoteLimits(frameBytes = 64, messageBytes = 2048, pendingBytes = 2048, treeNodes = 4, collectionEntries = 128)
        RemoteConnection(emptySet(), bounds, frames::addLast).use { sender ->
            RemoteConnection(emptySet(), bounds, send = { sender.receive(it, 0) }).use { receiver ->
                receiver.start()
                receiver.flush()
                sender.flush()
                while (frames.isNotEmpty()) receiver.receive(frames.removeFirst(), 0)
                val component = RemoteDeclaration(1, BuiltinProjection.PointerPress.type, ProjectionValue.Absent)
                val tree = RemoteTree(1, listOf(RemoteNode(component, emptyList(), emptyList())))
                val accepted = RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, tree)
                val oversized = RemoteMessage.Snapshot(2, 1, ProjectionValue.Text("x".repeat(1500)), tree)
                // The logical message fits. Its frame headers push the transfer over the shared byte budget.
                RemoteMessageCodec(bounds).encode(oversized)
                sender.enqueue(accepted)
                repeat(2) {
                    val failure = assertThrows(RemoteProtocolException::class.java) { sender.enqueue(oversized) }
                    assertEquals(RemoteFailure.ResourceLimit, failure.reason)
                }
                val replacement = accepted.copy(session = 3)
                sender.enqueue(replacement)
                sender.flush(100)
                assertEquals(listOf(accepted, replacement), frames.mapNotNull { receiver.receive(it, 1) })
            }
        }
    }

    @Test
    fun silentPeerExpiresNegotiationAndReleasesQueuedGreeting() {
        val frames = mutableListOf<ByteArray>()
        val connection = RemoteConnection(emptySet(), RemoteLimits(assemblyMillis = 10), frames::add)
        connection.start()
        connection.tick(100)
        assertEquals(RemoteFailure.TimedOut, assertThrows(RemoteProtocolException::class.java) { connection.tick(111) }.reason)
        assertThrows(IllegalStateException::class.java) { connection.flush() }
        assertEquals(0, frames.size)
    }

    @Test
    fun aGreetingAtOrAfterTheDeadlineCannotReviveANegotiationBeforeTheNextTick() {
        val limits = RemoteLimits(assemblyMillis = 10)
        val frames = mutableListOf<ByteArray>()
        RemoteConnection(emptySet(), limits, frames::add).use { sender ->
            sender.start()
            sender.flush()
        }
        val greeting = frames.single()
        for ((start, end) in listOf(100L to 110L, 100L to 99L, Long.MIN_VALUE to 1L)) {
            RemoteConnection(emptySet(), limits) { error("An expired peer cannot send a greeting") }.use { peer ->
                peer.start()
                peer.tick(start)
                peer.tick(start + 9)
                val failure = assertThrows(RemoteProtocolException::class.java) { peer.receive(greeting, end) }
                assertEquals(RemoteFailure.TimedOut, failure.reason)
                assertNull(peer.capabilities)
                assertThrows(IllegalStateException::class.java) { peer.flush() }
            }
        }
        RemoteConnection(emptySet(), limits) {}.use { peer ->
            peer.tick(100)
            peer.receive(greeting, 109)
            checkNotNull(peer.capabilities)
        }
    }

    @Test
    fun negotiationAndIncompleteMessageExpiryShareTheSameDeadline() {
        val limits = RemoteLimits(assemblyMillis = 10)
        RemoteConnection(emptySet(), limits) {}.use { peer ->
            peer.start()
            peer.tick(100)
            assertEquals(RemoteFailure.TimedOut, assertThrows(RemoteProtocolException::class.java) { peer.tick(110) }.reason)
        }
    }

    @Test
    fun negotiatesExactSchemasAndLimitsBeforeApplicationMessages() {
        val toClient = ArrayDeque<ByteArray>()
        val toServer = ArrayDeque<ByteArray>()
        // Negotiation assertions are independent of instrumented class-loading time; deadline tests use an injected clock.
        val limits = RemoteLimits(reconstructionMillis = 60_000)
        val server = RemoteConnection(setOf(BuiltinProjection.Row.type, BuiltinProjection.Column.type), limits, toClient::addLast)
        val client = RemoteConnection(setOf(BuiltinProjection.Row.type), limits.copy(frameBytes = 1024), toServer::addLast)
        try {
            server.start()
            assertNull(server.capabilities)
            server.flush()
            toClient.forEach { assertNull(client.receive(it, 0)) }
            toClient.clear()
            client.flush()
            toServer.forEach { assertNull(server.receive(it, 0)) }
            assertEquals(1024, server.capabilities?.limits?.frameBytes)
            assertEquals(setOf(BuiltinProjection.Row.type), server.capabilities?.types)
            server.send(RemoteMessage.Close(1, RemoteFailure.OwnerClosed))
            server.flush()
            assertEquals(RemoteMessage.Close(1, RemoteFailure.OwnerClosed), client.receive(toClient.single(), 0))
        } finally {
            server.close()
            client.close()
        }
    }

    @Test
    fun rejectsPrematureDataAndReleasesTransportAfterFailure() {
        val frames = mutableListOf<ByteArray>()
        RemoteFraming().send(RemoteMessageCodec().encode(RemoteMessage.Resynchronize(1)), frames::add)
        val connection = RemoteConnection(emptySet(), send = { error("No output expected.") })
        assertThrows(IllegalArgumentException::class.java) { connection.receive(frames.single(), 0) }
        assertThrows(IllegalStateException::class.java) { connection.flush() }
        assertNull(connection.capabilities)
    }

    @Test
    fun aFullQueueFailsExplicitlyAndCannotDeliverPartialActions() {
        val frames = ArrayDeque<ByteArray>()
        val bounds = RemoteLimits(frameBytes = 128, messageBytes = 256, collectionEntries = 32, treeNodes = 8, pendingBytes = 256)
        val connection = RemoteConnection(emptySet(), bounds, frames::addLast)
        val peer = RemoteConnection(emptySet(), bounds, send = { connection.receive(it, 0) })
        peer.start()
        peer.flush()
        val failure =
            assertThrows(RemoteProtocolException::class.java) {
                repeat(100) { connection.send(RemoteMessage.Resynchronize(1)) }
            }
        assertEquals(RemoteFailure.ResourceLimit, failure.reason)
        assertThrows(IllegalStateException::class.java) { connection.flush() }
        assertEquals(0, frames.size)
        peer.close()
    }

    @Test
    fun fragmentedBootstrapReservesTheNativeRoutingEnvelope() {
        val types = (0 until 2000).map { ProjectionType(ResourceId("test", "component_$it"), 1) }.toSet()
        val address = RemoteAddress(RemoteEndpoint.Proxy)
        val packets = mutableListOf<ByteArray>()
        RemotePacketStream(address, send = packets::add).use { stream ->
            RemoteConnection(types, RemotePacket.limits, stream::send).use { connection ->
                connection.start()
                connection.flush(64)
            }
        }
        check(1 < packets.size)
        check(packets.all { it.size <= RemoteLimits().frameBytes })
        RemoteConnection(types, RemotePacket.limits.copy(reconstructionMillis = 60_000)) {}.use { receiver ->
            packets.forEach { receiver.receive((RemotePacket.decode(it) as RemotePacket.Frame).bytes, 0) }
            assertEquals(types, receiver.capabilities?.types)
        }
    }

    @Test
    fun aSmallNegotiatedLimitDoesNotInvalidateThePendingBootstrapReply() {
        val types = (0 until 100).map { ProjectionType(ResourceId("test", "component_$it")) }.toSet()
        val address = RemoteAddress(RemoteEndpoint.Proxy)
        val toClient = ArrayDeque<ByteArray>()
        val toServer = ArrayDeque<ByteArray>()
        RemotePacketStream(address, send = toServer::addLast).use { stream ->
            RemoteConnection(types, RemotePacket.limits.copy(frameBytes = 64), toClient::addLast).use { server ->
                RemoteConnection(types, RemotePacket.limits, stream::send).use { client ->
                    server.start()
                    server.flush(64)
                    toClient.forEach { client.receive(it, 0) }
                    stream.limitTo(checkNotNull(client.capabilities).limits)
                    client.flush(64)
                    toServer.forEach { server.receive((RemotePacket.decode(it) as RemotePacket.Frame).bytes, 0) }
                    assertEquals(64, server.capabilities?.limits?.frameBytes)
                    assertEquals(types, server.capabilities?.types)
                }
            }
        }
    }
}

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.remote

import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Authenticated packet route with explicit native-application acknowledgements.
 */
internal class RemoteLifecycleHost(
    limits: RemoteLimits = RemotePacket.limits,
) : AutoCloseable {
    val events = mutableListOf<RemoteLifecycleEvent<Any>>()
    var listener: (RemoteLifecycleEvent<Any>) -> Unit = {}
    val outgoing = ArrayDeque<ByteArray>()
    private val incoming = ArrayDeque<ByteArray>()
    val service =
        RemoteScreenService<Unit, Any>(RemoteEndpoint.Server, { _, bytes -> outgoing.addLast(bytes) }, { throw it }, notify = { _, event ->
            events += event
            listener(event)
        })
    private val address: RemoteAddress
    private var sequence = 1L
    private val client =
        RemoteConnection(RemoteRegistry().also(RemoteBuiltins::register).types, limits) {
            incoming.addLast(RemotePacket.encode(RemotePacket.Frame(address, sequence++, it)))
        }

    init {
        service.join(Unit)
        service.enqueue(Unit, RemotePacket.encode(RemotePacket.Discovery))
        service.tick()
        val greeting = RemotePacket.decode(outgoing.removeFirst()) as RemotePacket.Frame
        address = greeting.address
        client.receive(greeting.bytes, 0)
        client.flush()
        while (incoming.isNotEmpty()) service.enqueue(Unit, incoming.removeFirst())
        service.tick()
    }

    /**
     * Advances the host and returns every complete message sent to the client.
     */
    fun drain(): List<RemoteMessage> {
        service.tick()
        return buildList {
            while (outgoing.isNotEmpty()) {
                val packet = RemotePacket.decode(outgoing.removeFirst()) as RemotePacket.Frame
                client.receive(packet.bytes, 0)?.let(::add)
            }
        }
    }

    /**
     * Sends one client message and runs the matching server tick.
     */
    fun send(message: RemoteMessage) {
        client.send(message)
        client.flush()
        while (incoming.isNotEmpty()) service.enqueue(Unit, incoming.removeFirst())
        service.tick()
    }

    override fun close() {
        listener = {}
        service.close()
        client.close()
    }
}

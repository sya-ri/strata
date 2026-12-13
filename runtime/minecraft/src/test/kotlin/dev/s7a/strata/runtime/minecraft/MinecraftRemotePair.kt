@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.runtime.remote.RemoteBuiltins
import dev.s7a.strata.runtime.remote.RemoteClientSession
import dev.s7a.strata.runtime.remote.RemoteComponentRuntime
import dev.s7a.strata.runtime.remote.RemoteMessage
import dev.s7a.strata.runtime.remote.RemoteMessageCodec
import dev.s7a.strata.runtime.remote.RemoteRegistry
import dev.s7a.strata.runtime.remote.RemoteServerSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText

/**
 * Owns both endpoints and their ordinary retained client host for one deterministic connection.
 */
internal class MinecraftRemotePair(
    content: UiScope.() -> Unit,
) : AutoCloseable {
    val profile = MinecraftProfileFixture.create()
    val incoming = mutableListOf<RemoteMessage>()
    private val outgoing = mutableListOf<RemoteMessage>()
    private val codec = RemoteMessageCodec()
    private val registry = RemoteRegistry().also(RemoteBuiltins::register)
    private val runtime = RemoteComponentRuntime()
    val server = RemoteServerSession(1, ProjectionValue.Text("Test"), registry.types, send = { outgoing.add(codec.decode(codec.encode(it))) }) { runtime.evaluate { Stack(content = content) } }
    val client: RemoteClientSession
    val host: MinecraftUiHost

    init {
        server.tick()
        client = RemoteClientSession(outgoing.removeAt(0) as RemoteMessage.Snapshot, registry, send = { incoming.add(codec.decode(codec.encode(it))) })
        host = createMinecraftUiHost(client.definition(UiText.Literal("Remote")), profile)
        host.attach()
        host.frame(SIZE)
    }

    /**
     * Delivers the primary press at the given logical frame position.
     */
    fun click(
        x: Int,
        y: Int,
    ) {
        host.dispatchPointer(PointerEvent.Press(IntOffset(x, y), PointerButton.Primary))
    }

    /**
     * Drains client input through one server tick and installs its replies.
     */
    fun synchronize() {
        client.flushEdits()
        val actions = incoming.toList()
        incoming.clear()
        actions.forEach(server::receive)
        server.tick()
        deliver()
    }

    /**
     * Delivers pending updates without polling another client edit.
     */
    fun deliver() {
        val responses = outgoing.toList()
        outgoing.clear()
        responses.forEach {
            when (it) {
                is RemoteMessage.Update -> client.receive(it)
                is RemoteMessage.Acknowledgement -> client.receive(it)
                else -> error("Unexpected server message: $it")
            }
        }
    }

    override fun close() {
        host.close()
        client.close()
        server.close()
    }

    /**
     * Frame size shared by both hosts in paired tests.
     */
    companion object {
        val SIZE = IntSize(200, 200)
    }
}

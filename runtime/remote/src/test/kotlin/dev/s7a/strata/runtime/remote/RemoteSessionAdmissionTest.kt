@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.remote

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.size
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Exercises typed message admission directly as well as the session cleanup and callback boundaries.
 */
internal class RemoteSessionAdmissionTest {
    @Test
    fun invalidServerInputCannotProjectAnotherFrameBeforeRejection() {
        val action = RemoteMessage.Action(1, 1, 1, type, ProjectionValue.Absent)
        for (invalid in listOf(action.copy(session = 2), action.copy(sequence = 2), action.copy(endpoint = 0), RemoteMessage.ControlApplied(1, 0))) {
            val outbound = mutableListOf<RemoteMessage>()
            val width = mutableStateOf(1)
            var evaluations = 0
            val registry = RemoteRegistry().also(RemoteBuiltins::register)
            RemoteServerSession(1, ProjectionValue.Absent, registry.types, send = outbound::add) {
                evaluations++
                evaluateComponentTree { Spacer(Modifier.size(width.value, 1)) }
            }.use { server ->
                server.tick()
                outbound.clear()
                width.value = 2
                val failure = assertThrows(RemoteProtocolException::class.java) { server.receive(invalid) }
                assertEquals(RemoteFailure.InvalidMessage, failure.reason)
                assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), server.status)
                assertEquals(1, evaluations)
                assertEquals(listOf(RemoteMessage.Close(1, RemoteFailure.InvalidMessage)), outbound)
            }
        }
    }

    @Test
    fun invalidInitialIdentityCannotInvokeAnExtensionDecoder() {
        var decoded = 0
        val registry = RemoteRegistry()
        registry.element(type, {
            decoded++
            it
        }) { _, _ -> evaluateComponentTree { Spacer() } }
        for (invalid in listOf(snapshot.copy(session = 0), snapshot.copy(revision = 0))) {
            assertThrows(RemoteProtocolException::class.java) { RemoteClientSession(invalid, registry) { error("Not admitted") } }
        }
        assertEquals(0, decoded)
    }

    @Test
    fun prebuiltTreesRespectNegotiatedLimitsBeforeDecodingOrFlushing() {
        val root = tree.nodes.getValue(1).declaration
        val child = RemoteDeclaration(2, type, ProjectionValue.Absent)
        val nested = RemoteTree(1, listOf(RemoteNode(root, children = listOf(2)), RemoteNode(child)))
        val decorated = RemoteTree(1, listOf(RemoteNode(root, modifiers = listOf(child))))
        for ((candidate, limits) in listOf(
            nested to RemoteLimits(treeNodes = 1),
            nested to RemoteLimits(valueDepth = 1),
            nested to RemoteLimits(valueEntries = 3),
            decorated to RemoteLimits(treeNodes = 1, collectionEntries = 1),
        )) {
            val oversized = snapshot.copy(tree = candidate, revision = 2)
            val wireFailure = assertThrows(RemoteProtocolException::class.java) { RemoteMessageCodec(limits).encode(oversized) }
            assertEquals(RemoteFailure.ResourceLimit, wireFailure.reason)
            var decoded = 0
            val registry = RemoteRegistry()
            registry.element(type, {
                decoded++
                it
            }) { _, _ -> evaluateComponentTree { Spacer() } }
            val failure = assertThrows(RemoteProtocolException::class.java) { RemoteClientSession(oversized, registry, limits) {}.close() }
            assertEquals(RemoteFailure.ResourceLimit, failure.reason)
            assertEquals(0, decoded)
            var polls = 0
            var releases = 0
            RemoteClientSession(snapshot, registry({ polls++ }, { releases++ }), limits) {}.use { client ->
                assertThrows(RemoteProtocolException::class.java) { client.receive(oversized) }
                assertEquals(RemoteSessionStatus.Closed(RemoteFailure.ResourceLimit), client.status)
                assertEquals(0, polls)
                assertEquals(1, releases)
            }
        }
    }

    @Test
    fun invalidLocalEndpointCannotFlushPendingEdits() {
        val sent = mutableListOf<RemoteMessage>()
        var actions: RemoteClientActions? = null
        var polls = 0
        val registry =
            registry({
                actions = it
                polls++
                if (1 < polls) it.send(1, type, ProjectionValue.Absent)
            }, {})
        RemoteClientSession(snapshot, registry, send = sent::add).use { client ->
            client.flushEdits()
            assertThrows(RemoteProtocolException::class.java) { checkNotNull(actions).send(0, type, ProjectionValue.Absent) }
            assertEquals(1, polls)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), client.status)
            assertEquals(listOf(RemoteMessage.Applied(1, 1), RemoteMessage.Close(1, RemoteFailure.InvalidMessage)), sent)
        }
    }

    @Test
    fun invalidReceiptsCloseAndReleaseClientStateWithoutAcceptingUnsentSequences() {
        for (sequence in listOf(0L, 1L)) {
            rejected { it.receive(RemoteMessage.Acknowledgement(1, sequence, 1)) }
            rejected { it.receive(RemoteMessage.ControlReceipt(1, sequence)) }
        }
    }

    @Test
    fun rejectedSnapshotsAndPatchesDoNotPollOrCommitLocalEdits() {
        rejected { it.receive(snapshot.copy(session = 2)) }
        rejected { it.receive(snapshot.copy(pausesGame = true)) }
        rejected { it.receive(snapshot.copy(revision = 0)) }
        val patch = RemotePatch.between(tree, tree)
        rejected { it.receive(RemoteMessage.Update(2, 1, 2, patch)) }
        rejected { it.receive(RemoteMessage.Update(1, 1, 1, patch)) }
    }

    @Test
    fun missingRevisionsRequestOneSnapshotWithoutReplayingActions() {
        val sent = mutableListOf<RemoteMessage>()
        val registry =
            registry({ actions ->
                if (sent.none { it is RemoteMessage.Action }) actions.send(1, type, ProjectionValue.Absent)
            }, {})
        RemoteClientSession(snapshot, registry, send = sent::add).use { client ->
            client.flushEdits()
            val acknowledgement = RemoteMessage.Acknowledgement(1, 1, 2)
            repeat(2) { client.receive(acknowledgement) }
            assertEquals(1, sent.filterIsInstance<RemoteMessage.Resynchronize>().size)
            client.receive(snapshot.copy(revision = 2))
            client.receive(acknowledgement)
            assertEquals(1, sent.filterIsInstance<RemoteMessage.Action>().size)
            assertEquals(RemoteMessage.Applied(1, 2), sent.last())
            assertEquals(RemoteSessionStatus.Open, client.status)
        }
    }

    private fun rejected(receive: (RemoteClientSession) -> Unit) {
        val sent = mutableListOf<RemoteMessage>()
        var polls = 0
        var releases = 0
        val registry = registry({ polls++ }, { releases++ })
        RemoteClientSession(snapshot, registry, send = sent::add).use { client ->
            assertThrows(RemoteProtocolException::class.java) { receive(client) }
            assertEquals(0, polls)
            assertEquals(1, releases)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), client.status)
        }
        assertEquals(listOf(RemoteMessage.Applied(1, 1), RemoteMessage.Close(1, RemoteFailure.InvalidMessage)), sent)
    }

    private fun registry(
        poll: (RemoteClientActions) -> Unit,
        release: () -> Unit,
    ): RemoteRegistry {
        val registry = RemoteRegistry()
        val key = RemoteStateKey(RemoteEditableValue::class)
        registry.element(type, { it }, { _, context ->
            context.states.prepare(1, key, { RemoteEditableValue(poll) }, {}, { release() })
        }) { _, _ -> evaluateComponentTree { Spacer() } }
        return registry
    }

    private val type = ProjectionType(ResourceId("test", "admission"), 1)
    private val tree = RemoteTree(1, listOf(RemoteNode(RemoteDeclaration(1, type, ProjectionValue.Absent), emptyList(), emptyList())))
    private val snapshot = RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, tree)
}

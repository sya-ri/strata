@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.remote

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiInputPolicy
import dev.s7a.strata.ui.UiInteractionMode
import dev.s7a.strata.ui.UiOperationResult
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.ui.UiRejection
import dev.s7a.strata.ui.UiSession
import dev.s7a.strata.ui.UiSessionStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Verifies extension preparation and cleanup failures cannot retain partially installed client state.
 */
internal class RemoteClientLifetimeTest {
    @Test
    fun rejectedCloseDuringEvaluationPreservesTheSessionForOwnerCleanup() {
        val released = mutableListOf<Long>()
        val outgoing = mutableListOf<RemoteMessage>()
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        registry.element(TYPE, { it }, { _, context ->
            context.states.prepare(context.identity, key, { Owned(context.identity) }, {}, { released.add(it.identity) })
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        val client = RemoteClientSession(RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, tree(listOf(node(1, 1)))), registry, send = outgoing::add)
        client.use { _ ->
            createRuntimeUiSession {
                assertThrows(IllegalStateException::class.java) { client.close() }
                assertEquals(RemoteSessionStatus.Open, client.status)
                assertEquals(1, client.nodeCount)
                assertEquals(emptyList<Long>(), released)
                evaluateComponentTree { Spacer() }
            }.use { host ->
                host.attach()
                host.frame(Constraints.fixed(8, 8))
            }
        }
        assertEquals(RemoteSessionStatus.Closed(RemoteFailure.PeerClosed), client.status)
        assertEquals(0, client.nodeCount)
        assertEquals(listOf(1L), released)
        assertEquals(listOf(RemoteMessage.Applied(1, 1), RemoteMessage.Close(1, RemoteFailure.PeerClosed)), outgoing)
    }

    @Test
    fun exhaustedControlSequencesRejectNewIntentWithoutReusingThePendingReceipt() {
        val outgoing = mutableListOf<RemoteMessage>()
        val registry = RemoteRegistry()
        registry.element(TYPE, { it }) { _, _ -> evaluateComponentTree { Spacer() } }
        val snapshot = RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, tree(listOf(node(1, 1))))
        RemoteClientSession(snapshot, registry, send = outgoing::add).use { client ->
            val controls = client.uiSession
            controls.javaClass.getDeclaredField("sequence").apply {
                isAccessible = true
                setLong(controls, Long.MAX_VALUE - 1)
            }
            assertEquals(UiOperationResult.Accepted, controls.switch(UiPresentation.Hud))
            assertEquals(UiOperationResult.Rejected(UiRejection.Capacity), controls.switch(UiPresentation.Screen))
            assertEquals(
                Long.MAX_VALUE,
                outgoing
                    .filterIsInstance<RemoteMessage.ControlRequest>()
                    .single()
                    .state.sequence,
            )
            client.receive(RemoteMessage.ControlReceipt(1, Long.MAX_VALUE, null))
            assertEquals(RemoteSessionStatus.Open, client.status)
        }
    }

    @Test
    fun failedControlRequestsReleaseStateAndRejectLaterRequests() {
        ControlOperation.entries.forEach { operation ->
            val released = mutableListOf<Long>()
            val outgoing = mutableListOf<RemoteMessage>()
            val failure = RemoteProtocolException(RemoteFailure.ResourceLimit, "Control queue is full.")
            val registry = RemoteRegistry()
            val key = RemoteStateKey(Owned::class)
            registry.element(TYPE, { it }, { _, context ->
                context.states.prepare(context.identity, key, { Owned(context.identity) }, {}, { released.add(it.identity) })
            }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
            RemoteClientSession(RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, tree(listOf(node(1, 1)))), registry, send = {
                if (it is RemoteMessage.ControlRequest) throw failure
                outgoing.add(it)
            }).use { client ->
                assertSame(failure, assertThrows(RemoteProtocolException::class.java) { operation.request(client.uiSession) })
                assertEquals(RemoteSessionStatus.Closed(RemoteFailure.ResourceLimit), client.status)
                assertEquals(UiSessionStatus.Closed(RemoteFailure.ResourceLimit.uiReason), client.uiSession.status)
                assertEquals(0, client.nodeCount)
                assertEquals(listOf(1L), released)
                assertEquals(listOf(RemoteMessage.Applied(1, 1), RemoteMessage.Close(1, RemoteFailure.ResourceLimit)), outgoing)
                assertEquals(UiOperationResult.Rejected(UiRejection.Closed), operation.request(client.uiSession))
            }
            assertEquals(listOf(1L), released)
            assertEquals(2, outgoing.size)
        }
    }

    @Test
    fun failedControlRequestRemainsPrimaryWhenReleaseAndCloseNotificationAlsoFail() {
        val failure = IllegalStateException("Control send failed.")
        val cleanup = IllegalStateException("Extension release failed.")
        val notification = IllegalStateException("Close send failed.")
        var releases = 0
        var notifications = 0
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        registry.element(TYPE, { it }, { _, context ->
            context.states.prepare(context.identity, key, { Owned(context.identity) }, {}, {
                releases++
                throw cleanup
            })
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        RemoteClientSession(RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, tree(listOf(node(1, 1)))), registry, send = {
            val sendFailure =
                when (it) {
                    is RemoteMessage.ControlRequest -> failure
                    is RemoteMessage.Close -> notification.also { notifications++ }
                    else -> null
                }
            sendFailure?.let { cause -> throw cause }
        }).use { client ->
            assertSame(failure, assertThrows(IllegalStateException::class.java) { client.uiSession.switch(UiPresentation.Hud) })
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), client.status)
            assertEquals(listOf(cleanup), failure.suppressed.toList())
            assertEquals(listOf(notification), cleanup.suppressed.toList())
            assertEquals(0, client.nodeCount)
        }
        assertEquals(1, releases)
        assertEquals(1, notifications)
    }

    @Test
    fun aFullClientPatchReplacesThirtyOneIdentitiesWithoutAnIntermediateEmptyScreen() {
        val released = mutableListOf<Long>()
        val outgoing = mutableListOf<RemoteMessage>()
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        val limits = RemoteLimits(collectionEntries = 32, treeNodes = 32)
        registry.element(TYPE, { requireNotNull(it as? ProjectionValue.Integer).value }, { start, context ->
            for (id in start until start + 31) {
                context.states.prepare(id, key, { Owned(id) }, {}, { released.add(it.identity) })
            }
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        val first = tree(listOf(node(1, 1)))
        val next = tree(listOf(node(1, 32)))
        val snapshot = RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, first)
        RemoteClientSession(snapshot, registry, limits, outgoing::add).use { client ->
            client.receive(RemoteMessage.Update(1, 1, 2, RemotePatch.between(first, next)))
            assertEquals(RemoteSessionStatus.Open, client.status)
            assertEquals(listOf(RemoteMessage.Applied(1, 1), RemoteMessage.Applied(1, 2)), outgoing)
            assertEquals((1L..31L).toList(), released)
        }
        assertEquals((1L..62L).toList(), released)
    }

    @Test
    fun excessTypedStateDoesNotAcknowledgeOrAllocateTheRejectedKey() {
        val released = mutableListOf<Long>()
        val outgoing = mutableListOf<RemoteMessage>()
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        val limits = RemoteLimits(collectionEntries = 2, treeNodes = 2)
        registry.element(TYPE, { requireNotNull(it as? ProjectionValue.Integer).value }, { count, context ->
            for (id in 1L..count) {
                context.states.prepare(id, key, { Owned(id) }, {}, { released.add(it.identity) })
            }
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        val first = tree(listOf(node(1, 1)))
        val next = tree(listOf(node(1, 3)))
        val snapshot = RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, first)
        RemoteClientSession(snapshot, registry, limits, outgoing::add).use { client ->
            val update = RemoteMessage.Update(1, 1, 2, RemotePatch.between(first, next))
            val failure = assertThrows(RemoteProtocolException::class.java) { client.receive(update) }
            assertEquals(RemoteFailure.ResourceLimit, failure.reason)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.ResourceLimit), client.status)
            assertEquals(listOf(RemoteMessage.Applied(1, 1), RemoteMessage.Close(1, RemoteFailure.ResourceLimit)), outgoing)
        }
        assertEquals(listOf(2L, 1L), released)
    }

    @Test
    fun preparationFailureDiscardsUnpublishedStateBeforeClosingTheSession() {
        val released = mutableListOf<Long>()
        val outgoing = mutableListOf<RemoteMessage>()
        val failure = IllegalStateException("extension preparation failed")
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        registry.element(TYPE, { requireNotNull(it as? ProjectionValue.Integer).value }, { value, context ->
            context.states.prepare(context.identity, key, { Owned(context.identity) }, {}, { released.add(it.identity) })
            if (value == 2L) throw failure
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        val first = tree(listOf(node(1, 1)))
        val client = RemoteClientSession(RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, first), registry, send = outgoing::add)
        val next = tree(listOf(node(1, 1, listOf(2)), node(2, 2)))
        assertSame(failure, assertThrows(IllegalStateException::class.java) { client.receive(RemoteMessage.Update(1, 1, 2, RemotePatch.between(first, next))) })
        assertEquals(listOf(2L, 1L), released)
        assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), client.status)
        assertEquals(listOf(RemoteMessage.Applied(1, 1)), outgoing.filterIsInstance<RemoteMessage.Applied>())
        assertEquals(RemoteFailure.InvalidMessage, outgoing.filterIsInstance<RemoteMessage.Close>().single().reason)
        client.close()
        assertEquals(2, released.size)
    }

    @Test
    fun releaseFailureStillNotifiesPeerAndPreservesFirstFailure() {
        val outgoing = mutableListOf<RemoteMessage>()
        val failure = IllegalStateException("extension release failed")
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        registry.element(TYPE, { it }, { _, context ->
            context.states.prepare(context.identity, key, { Owned(context.identity) }, {}, { throw failure })
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        val client = RemoteClientSession(RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, tree(listOf(node(1, 1)))), registry, send = outgoing::add)
        assertSame(failure, assertThrows(IllegalStateException::class.java) { client.close() })
        assertEquals(RemoteFailure.PeerClosed, outgoing.filterIsInstance<RemoteMessage.Close>().single().reason)
        client.close()
        assertEquals(2, outgoing.size)
    }

    @Test
    fun retirementFailureClosesSurvivingAndNewEditableEntriesWithoutReleasingTheFailedEntryTwice() {
        val released = mutableListOf<Long>()
        val outgoing = mutableListOf<RemoteMessage>()
        val failure = IllegalStateException("retirement failed")
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        registry.element(TYPE, { it }, { _, context ->
            context.states.prepare(context.identity, key, { Owned(context.identity) }, {}, { value ->
                released.add(value.identity)
                if (value.identity == 2L) throw failure
            })
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        val first = tree(listOf(node(1, 1, listOf(2)), node(2, 2)))
        val client = RemoteClientSession(RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, first), registry, send = outgoing::add)
        val next = tree(listOf(node(1, 1, listOf(3)), node(3, 3)))
        assertSame(
            failure,
            assertThrows(IllegalStateException::class.java) {
                client.receive(RemoteMessage.Update(1, 1, 2, RemotePatch.between(first, next)))
            },
        )
        assertEquals(listOf(2L, 3L, 1L), released)
        assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), client.status)
        assertEquals(RemoteFailure.InvalidMessage, outgoing.filterIsInstance<RemoteMessage.Close>().single().reason)
        client.close()
        assertEquals(3, released.size)
    }

    @Test
    fun closingTheStoreFromAnUpdateCallbackClosesTheSessionAndCannotPublishTheNextRevision() {
        val released = mutableListOf<Long>()
        val outgoing = mutableListOf<RemoteMessage>()
        val registry = RemoteRegistry()
        val key = RemoteStateKey(Owned::class)
        registry.element(TYPE, { requireNotNull(it as? ProjectionValue.Integer).value }, { value, context ->
            context.states.prepare(context.identity, key, { Owned(context.identity) }, {
                if (value == 2L) context.states.close()
            }, { released.add(it.identity) })
        }) { _, context -> evaluateComponentTree { Spacer(context.modifier, context.key) } }
        val first = tree(listOf(node(1, 1)))
        val client = RemoteClientSession(RemoteMessage.Snapshot(1, 1, ProjectionValue.Absent, first), registry, send = outgoing::add)
        val next = tree(listOf(node(1, 2)))
        assertThrows(IllegalStateException::class.java) {
            client.receive(RemoteMessage.Update(1, 1, 2, RemotePatch.between(first, next)))
        }
        assertEquals(listOf(1L), released)
        assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), client.status)
        assertEquals(listOf(RemoteMessage.Applied(1, 1)), outgoing.filterIsInstance<RemoteMessage.Applied>())
        assertEquals(RemoteFailure.InvalidMessage, outgoing.filterIsInstance<RemoteMessage.Close>().single().reason)
        client.close()
        assertEquals(1, released.size)
    }

    private fun node(
        identity: Long,
        value: Long,
        children: List<Long> = emptyList(),
    ): RemoteNode = RemoteNode(RemoteDeclaration(identity, TYPE, ProjectionValue.Integer(value)), emptyList(), children)

    private fun tree(nodes: List<RemoteNode>): RemoteTree = RemoteTree(1, nodes)

    private class Owned(
        val identity: Long,
    ) : RemoteEditableValue {
        override fun flushEdits(actions: RemoteClientActions) = Unit
    }

    private enum class ControlOperation {
        Presentation,
        InputPolicy,
        Interaction,
        ;

        fun request(session: UiSession): UiOperationResult =
            when (this) {
                Presentation -> session.switch(UiPresentation.Hud)
                InputPolicy -> session.setInputPolicy(UiInputPolicy.All)
                Interaction -> session.setInteractionMode(UiInteractionMode.Cursor)
            }
    }

    private companion object {
        val TYPE = ProjectionType(ResourceId("test", "owned"))
    }
}

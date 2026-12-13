@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.remote

import dev.s7a.strata.component.Canvas
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.size
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.RuntimeExecutionOwner
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.PlatformText
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiCategory
import dev.s7a.strata.ui.UiCloseReason
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.ui.UiSessionStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/**
 * Real negotiated messages prove event timing, ownership, reentrant controls, and terminal ordering.
 */
internal class RemoteLifecycleEventTest {
    @Test
    fun acknowledgementsEmitOnlyAppliedChangesAndDisconnectClosesEveryOwnerFirst() {
        Host().use { fixture ->
            val owner = Any()
            val other = Any()
            val category = UiCategory(ResourceId("example", "map"))
            val first = fixture.service.open(owner, Unit, UiDefinition(presentation = UiPresentation.Hud, category = category) { Spacer() })
            val second = fixture.service.open(other, Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
            assertNull(first.uiSession.presentation)
            assertEquals(1, fixture.events.size)
            val snapshots = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>()
            snapshots.forEach { fixture.send(RemoteMessage.ControlApplied(it.session, checkNotNull(it.control).sequence)) }
            snapshots.forEach { fixture.send(RemoteMessage.ControlApplied(it.session, checkNotNull(it.control).sequence)) }
            assertEquals(2, fixture.events.filterIsInstance<RemoteLifecycleEvent.Opened<Any>>().size)
            val opened = fixture.events.filterIsInstance<RemoteLifecycleEvent.Opened<Any>>().first()
            assertSame(owner, opened.owner)
            assertSame(first.uiSession, opened.session)
            assertEquals(category, opened.category)

            first.uiSession.switch(UiPresentation.Screen)
            first.uiSession.switch(UiPresentation.Hud)
            val superseded = fixture.drain().filterIsInstance<RemoteMessage.Control>()
            superseded.forEach { fixture.send(RemoteMessage.ControlApplied(first.identity, it.state.sequence)) }
            assertTrue(fixture.events.none { it is RemoteLifecycleEvent.PresentationChanged<*> })
            first.uiSession.switch(UiPresentation.Screen)
            val applied = fixture.drain().filterIsInstance<RemoteMessage.Control>().single()
            fixture.send(RemoteMessage.ControlApplied(first.identity, applied.state.sequence))
            fixture.send(RemoteMessage.ControlApplied(first.identity, applied.state.sequence))
            val change = fixture.events.filterIsInstance<RemoteLifecycleEvent.PresentationChanged<Any>>().single()
            assertEquals(UiPresentation.Hud, change.previous)
            assertEquals(UiPresentation.Screen, change.presentation)
            assertSame(opened.session, change.session)
            fixture.send(RemoteMessage.Resynchronize(first.identity))
            fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().forEach { fixture.send(RemoteMessage.ControlApplied(it.session, checkNotNull(it.control).sequence)) }
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.PresentationChanged<Any>>().size)

            fixture.service.disconnect(Unit)
            fixture.service.disconnect(Unit)
            fixture.send(RemoteMessage.ControlApplied(first.identity, applied.state.sequence))
            val closed = fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>()
            assertEquals(setOf(first.identity, second.identity), closed.map { it.identity }.toSet())
            assertTrue(closed.all { it.reason == UiCloseReason.Disconnected && it.session.status is UiSessionStatus.Closed })
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Disconnected>().size)
            assertTrue(fixture.events.last() is RemoteLifecycleEvent.Disconnected)
        }
    }

    @Test
    fun anOverBudgetUpdateClosesOnlyItsSourceAndNeverPublishesAnOversizedFrame() {
        Host(RemotePacket.limits.copy(treeNodes = 3)).use { fixture ->
            val size = mutableStateOf(1)
            val count = mutableStateOf(1)
            val hud = fixture.service.open(Any(), Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer(Modifier.size(size.value, 1)) })
            val screen = fixture.service.open(Any(), Unit, UiDefinition { Column { repeat(count.value) { Spacer() } } })
            val initial = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>()
            assertEquals(3, initial.sumOf { it.tree.nodes.size })
            initial.forEach { fixture.send(RemoteMessage.ControlApplied(it.session, checkNotNull(it.control).sequence)) }

            count.value = 2
            assertEquals(listOf(RemoteMessage.Close(screen.identity, RemoteFailure.ResourceLimit)), fixture.drain())
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.ResourceLimit), screen.status)
            assertEquals(UiSessionStatus.Closed(UiCloseReason.ResourceLimit), screen.uiSession.status)
            assertEquals(listOf(screen.identity), fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().map { it.identity })
            assertEquals(RemoteSessionStatus.Open, hud.status)
            size.value = 2
            val update = fixture.drain().single() as RemoteMessage.Update
            assertEquals(hud.identity, update.session)
            assertEquals(2L, update.revision)
            val replacement = fixture.service.open(Any(), Unit, UiDefinition { Column { Spacer() } })
            assertEquals(replacement.identity, (fixture.drain().single() as RemoteMessage.Snapshot).session)
            screen.close()
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().size)
        }
    }

    @Test
    fun oversizedOrUnsupportedOpeningsLeaveAnUnrelatedQueuedHudAvailable() {
        val limits = RemotePacket.limits.copy(treeNodes = 3, valueEntries = 4096, messageBytes = 4096, frameBytes = 256, collectionEntries = 256, pendingBytes = 4096)
        Host(limits).use { fixture ->
            val owner = Any()
            val hud = fixture.service.open(owner, Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
            val excessive = fixture.service.open(owner, Unit, UiDefinition { Column { repeat(3) { Spacer() } } })
            val oversized = fixture.service.open(owner, Unit, UiDefinition(title = UiText.Literal("x".repeat(4096))) { Spacer() })
            val type = ProjectionType(ResourceId("example", "missing_renderer"))
            val canvas =
                fixture.service.open(
                    owner,
                    Unit,
                    UiDefinition {
                        Canvas(RemoteCanvas.source(type, Unit) { error("Unsupported renderer must not encode.") }, IntSize(8, 8))
                    },
                )
            val messages = fixture.drain()
            assertEquals(hud.identity, messages.filterIsInstance<RemoteMessage.Snapshot>().single().session)
            assertEquals(
                listOf(
                    RemoteMessage.Close(excessive.identity, RemoteFailure.ResourceLimit),
                    RemoteMessage.Close(oversized.identity, RemoteFailure.ResourceLimit),
                    RemoteMessage.Close(canvas.identity, RemoteFailure.UnsupportedType),
                ),
                messages.filterIsInstance<RemoteMessage.Close>(),
            )
            assertEquals(RemoteSessionStatus.Open, hud.status)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.UnsupportedType), canvas.status)
            assertEquals(3, fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().size)
        }
    }

    @Test
    fun listenersCanCloseAndReplaceWithoutRevivingTheOldSession() {
        Host().use { fixture ->
            val owner = Any()
            var replacement: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Opened) {
                    event.session.close()
                } else if (event is RemoteLifecycleEvent.Closed && replacement == null) {
                    replacement = fixture.service.open(owner, Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
                }
            }
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val initial = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().single()
            fixture.send(RemoteMessage.ControlApplied(first.identity, checkNotNull(initial.control).sequence))
            assertTrue(first.uiSession.status is UiSessionStatus.Closed)
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Opened<Any>>().size)
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().size)
            assertEquals(RemoteSessionStatus.Open, checkNotNull(replacement).status)
            fixture.listener = {}
        }
    }

    @Test
    fun recursivelyOpeningFromTerminalNotificationsHasABoundedEventBudget() {
        val failures = mutableListOf<Throwable>()
        var notifications = 0
        lateinit var service: RemoteScreenService<Unit, Any>
        service =
            RemoteScreenService(RemoteEndpoint.Server, { _, _ -> }, failures::add, notify = { _, event ->
                if (event is RemoteLifecycleEvent.Closed) {
                    notifications++
                    service.open(Any(), Unit, UiDefinition { Spacer() })
                }
            })
        service.use {
            val original = service.open(Any(), Unit, UiDefinition { Spacer() })
            assertTrue(original.uiSession.status is UiSessionStatus.Closed)
            assertEquals(65, notifications)
            assertEquals(RemoteFailure.ResourceLimit, (failures.single() as RemoteProtocolException).reason)
        }
    }

    @Test
    fun optionalAdmissionPreservesOwnershipAndTheLiveScreenOnUnavailableTitles() {
        val owner = Any()
        val type = ProjectionType(ResourceId("test", "extra"))
        val definition = UiDefinition { Spacer() }
        RemoteScreenService<Unit, Any>(RemoteEndpoint.Server, { _, _ -> }, { throw it }).use { service ->
            assertNull(service.openOrNull(owner, Unit, definition))
            assertTrue(service.tryRegister(owner, type))
            assertFalse(service.tryRegister(Any(), type))
            service.close()
            assertNull(service.openOrNull(owner, Unit, definition))
            assertFalse(service.tryRegister(owner, type))
        }
        Host().use { fixture ->
            val screen = checkNotNull(fixture.service.openOrNull(owner, Unit, definition))
            assertNull(fixture.service.openOrNull(owner, Unit, definition))
            assertEquals(screen.identity, (fixture.drain().single() as RemoteMessage.Snapshot).session)
            val unavailable = UiDefinition(title = UiText.Platform(object : PlatformText {})) { error("Rejected title evaluated.") }
            val failed = checkNotNull(fixture.service.openOrNull(owner, Unit, unavailable))
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.UnsupportedType), failed.status)
            val malformed = UiDefinition(title = UiText.Literal("\uD800")) { error("Malformed title evaluated.") }
            val invalid = checkNotNull(fixture.service.openOrNull(owner, Unit, malformed))
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.InvalidMessage), invalid.status)
            assertEquals(RemoteSessionStatus.Open, screen.status)
            assertTrue(fixture.drain().isEmpty())
            assertEquals(listOf(failed.identity, invalid.identity), fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().map { it.identity })
        }
    }

    @Test
    fun optionalOwnerAndIdentityRejectionDoNotConsumeDefinitions() {
        val owner = Any()
        val extension = ProjectionType(ResourceId("test", "owner"))
        val definition = UiDefinition { Spacer() }
        Host().use { fixture ->
            RuntimeExecutionOwner().run {
                assertNull(fixture.service.openOrNull(owner, Unit, definition))
                assertFalse(fixture.service.tryRegister(owner, extension))
            }
            assertTrue(fixture.service.tryRegister(owner, extension))
            fixture.service.javaClass.getDeclaredField("nextSession").apply {
                isAccessible = true
                setLong(fixture.service, Long.MAX_VALUE)
            }
            assertNull(fixture.service.openOrNull(owner, Unit, definition))
            assertTrue(fixture.drain().isEmpty())
        }
        Host().use { fresh ->
            assertEquals(RemoteSessionStatus.Open, fresh.service.openOrNull(owner, Unit, definition)?.status)
        }
    }

    @Test
    fun optionalReentrantOpeningsStopBeforeConsumingTheExcessDefinition() {
        Host(RemotePacket.limits.copy(hudSessions = 0)).use { fixture ->
            var events = 0
            var rejected: UiDefinition? = null
            val owner = Any()
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed) {
                    events++
                    val next = UiDefinition(presentation = UiPresentation.Hud) { Spacer() }
                    if (fixture.service.openOrNull(owner, Unit, next) == null) rejected = next
                }
            }
            fixture.service.open(owner, Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
            assertEquals(65, events)
            fixture.listener = {}
            Host().use { fresh ->
                assertEquals(RemoteSessionStatus.Open, fresh.service.openOrNull(owner, Unit, checkNotNull(rejected))?.status)
            }
        }
    }

    @Test
    fun rejectedOwnerWithdrawalPreservesSchemasUntilAnAdmittedRetry() {
        val owner = Any()
        val other = Any()
        val extension = ProjectionType(ResourceId("example", "withdrawal"), 1)
        lateinit var service: RemoteScreenService<Unit, Any>
        service =
            RemoteScreenService(RemoteEndpoint.Server, { _, _ -> }, { throw it }, notify = { _, event ->
                if (event is RemoteLifecycleEvent.Closed) {
                    repeat(64) { service.ownerDisabled(other) }
                    val failure = assertThrows(RemoteProtocolException::class.java) { service.ownerDisabled(owner) }
                    assertEquals(RemoteFailure.ResourceLimit, failure.reason)
                }
            })
        service.use {
            service.register(owner, extension)
            service.open(Any(), Unit, UiDefinition { Spacer() })
            assertThrows(IllegalArgumentException::class.java) { service.register(other, extension) }
            service.ownerDisabled(owner)
            service.register(other, extension)
        }
    }

    @Test
    fun unavailableOpeningAndListenerFailureDoNotInventReadiness() {
        val failures = mutableListOf<Throwable>()
        val events = mutableListOf<RemoteLifecycleEvent<Any>>()
        RemoteScreenService<Unit, Any>(RemoteEndpoint.Server, { _, _ -> }, failures::add, notify = { _, event ->
            events += event
            error("Listener failed")
        }).use { service ->
            val handle = service.open(Any(), Unit, UiDefinition { Spacer() })
            assertTrue(handle.uiSession.status is UiSessionStatus.Closed)
            assertEquals(UiCloseReason.Unsupported, (events.single() as RemoteLifecycleEvent.Closed).reason)
            assertEquals(1, failures.size)
            handle.close()
            service.disconnect(Unit)
            assertEquals(1, events.size)
        }
    }

    @Test
    fun serviceCloseRejectsAdmissionBeforeTerminalListenersRun() {
        Host().use { fixture ->
            val owner = Any()
            val definition = UiDefinition { Spacer() }
            val extension = ProjectionType(ResourceId("example", "terminal"), 1)
            val handle = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            fixture.drain()
            var terminalEvents = 0
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed || event is RemoteLifecycleEvent.Disconnected) {
                    terminalEvents++
                    assertThrows(IllegalStateException::class.java) { fixture.service.join(Unit) }
                    assertThrows(IllegalStateException::class.java) { fixture.service.register(owner, extension) }
                    assertThrows(IllegalStateException::class.java) { fixture.service.open(owner, Unit, definition) }
                }
            }
            fixture.service.close()
            fixture.service.close()
            fixture.service.enqueue(Unit, RemotePacket.encode(RemotePacket.Discovery))
            assertTrue(fixture.drain().isEmpty())
            assertEquals(2, terminalEvents)
            assertTrue(handle.uiSession.status is UiSessionStatus.Closed)
            assertNull(fixture.service.capabilities(Unit))
            Host().use { replacement ->
                assertEquals(RemoteSessionStatus.Open, replacement.service.open(owner, Unit, definition).status)
            }
        }
    }

    @Test
    fun closingFromAReplacedConnectionListenerDoesNotInstallANewPeer() {
        Host().use { fixture ->
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Disconnected) fixture.service.close()
            }
            fixture.service.join(Unit)
            fixture.service.enqueue(Unit, RemotePacket.encode(RemotePacket.Discovery))
            fixture.service.tick()
            assertTrue(fixture.outgoing.isEmpty())
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Disconnected>().size)
        }
    }

    @Test
    fun joiningAfterAQueuedServiceCloseDoesNotReviveTheConnection() {
        Host().use { fixture ->
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Opened) {
                    fixture.service.close()
                    fixture.service.join(Unit)
                }
            }
            val handle = fixture.service.open(Any(), Unit, UiDefinition { Spacer() })
            val snapshot = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().single()
            fixture.send(RemoteMessage.ControlApplied(handle.identity, checkNotNull(snapshot.control).sequence))
            fixture.service.enqueue(Unit, RemotePacket.encode(RemotePacket.Discovery))
            fixture.service.tick()
            assertTrue(fixture.outgoing.isEmpty())
            assertTrue(handle.uiSession.status is UiSessionStatus.Closed)
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Disconnected>().size)
        }
    }

    @ParameterizedTest
    @EnumSource(Retirement::class)
    fun retiringAConnectionFromAReplacedScreenListenerDoesNotEvaluateTheNextDefinition(retirement: Retirement) {
        Host().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            fixture.drain()
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    when (retirement) {
                        Retirement.Service -> fixture.service.close()
                        Retirement.Disconnect -> fixture.service.disconnect(Unit)
                        Retirement.Reconnect -> fixture.service.join(Unit)
                    }
                }
            }
            var evaluations = 0
            val result =
                runCatching {
                    fixture.service.open(
                        owner,
                        Unit,
                        UiDefinition {
                            evaluations += 1
                            Spacer()
                        },
                    )
                }
            assertEquals(0, evaluations)
            val replacement = result.getOrThrow()
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.Disconnected), replacement.status)
            assertTrue(replacement.uiSession.status is UiSessionStatus.Closed)
            assertNull(fixture.service.capabilities(Unit))
            assertEquals(listOf(first.identity, replacement.identity), fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().map { it.identity })
        }
    }

    @Test
    fun openingAScreenFromAReplacementListenerKeepsOneForeground() {
        Host().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            var newer: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    newer = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
                }
            }
            val pending = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val latest = checkNotNull(newer)
            assertEquals(1, listOf(pending, latest).count { it.status == RemoteSessionStatus.Open })
            assertEquals(listOf(RemoteFailure.Replaced), listOf(pending, latest).mapNotNull { (it.status as? RemoteSessionStatus.Closed)?.reason })
        }
    }

    @Test
    fun aNewerScreenOpenedDuringHudPromotionWinsTheForeground() {
        Host().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val hud = fixture.service.open(owner, Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
            fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().forEach { snapshot ->
                fixture.send(RemoteMessage.ControlApplied(snapshot.session, checkNotNull(snapshot.control).sequence))
            }
            var newer: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    newer = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
                }
            }
            hud.uiSession.switch(UiPresentation.Screen)
            val latest = checkNotNull(newer)
            assertEquals(1, listOf(hud, latest).count { it.status == RemoteSessionStatus.Open })
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.Replaced), hud.status)
            assertEquals(RemoteSessionStatus.Open, latest.status)
        }
    }

    @Test
    fun aReentrantHudOpenRespectsCapacityUntilPromotionIsSent() {
        Host(RemotePacket.limits.copy(hudSessions = 1)).use { fixture ->
            assertEquals(1, checkNotNull(fixture.service.capabilities(Unit)).limits.hudSessions)
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val hud = fixture.service.open(owner, Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
            fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().forEach { snapshot ->
                fixture.send(RemoteMessage.ControlApplied(snapshot.session, checkNotNull(snapshot.control).sequence))
            }
            var added: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    added = fixture.service.open(owner, Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
                }
            }
            hud.uiSession.switch(UiPresentation.Screen)
            val extra = checkNotNull(added)
            val messages = fixture.drain()
            if (extra.status == RemoteSessionStatus.Open) {
                val promotion = messages.indexOfFirst { it is RemoteMessage.Control && it.session == hud.identity && it.state.presentation == UiPresentation.Screen }
                val admission = messages.indexOfFirst { it is RemoteMessage.Snapshot && it.session == extra.identity }
                assertTrue(promotion in 0..<admission, "Promotion $promotion must precede HUD admission $admission.")
            } else {
                assertEquals(RemoteSessionStatus.Closed(RemoteFailure.ResourceLimit), extra.status)
            }
        }
    }

    @Test
    fun anUnsupportedQueuedTitleClosesItsPendingHandleBeforeReporting() {
        Host().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            var queued: RemoteScreenSession? = null
            var evaluations = 0
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    queued =
                        fixture.service.open(
                            owner,
                            Unit,
                            UiDefinition(title = UiText.Platform(object : PlatformText {})) {
                                evaluations += 1
                                Spacer()
                            },
                        )
                }
            }
            val failure = assertThrows(RemoteProtocolException::class.java) { fixture.service.open(owner, Unit, UiDefinition { Spacer() }) }
            assertEquals(RemoteFailure.UnsupportedType, failure.reason)
            val pending = checkNotNull(queued)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.UnsupportedType), pending.status)
            assertEquals(UiSessionStatus.Closed(UiCloseReason.Unsupported), pending.uiSession.status)
            assertEquals(0, evaluations)
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().count { it.identity == pending.identity })
        }
    }

    @Test
    fun anUnsupportedQueuedTitleDoesNotStrandAnAlreadyQueuedServiceClose() {
        Host().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    fixture.service.open(owner, Unit, UiDefinition(title = UiText.Platform(object : PlatformText {})) { Spacer() })
                    fixture.service.close()
                }
            }
            assertThrows(RemoteProtocolException::class.java) { fixture.service.open(owner, Unit, UiDefinition { Spacer() }) }
            assertNull(fixture.service.capabilities(Unit))
            assertThrows(IllegalStateException::class.java) { fixture.service.join(Unit) }
        }
    }

    @Test
    fun aFailedOpeningKeepsItsPrimaryFailureWhenTheCloseListenerAlsoFails() {
        Host().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val cleanupFailure = IllegalStateException("Close listener failed.")
            var queued: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed) {
                    if (event.identity == first.identity) {
                        queued = fixture.service.open(owner, Unit, UiDefinition(title = UiText.Platform(object : PlatformText {})) { Spacer() })
                        fixture.service.close()
                    } else {
                        throw cleanupFailure
                    }
                }
            }
            val failure = assertThrows(RemoteProtocolException::class.java) { fixture.service.open(owner, Unit, UiDefinition { Spacer() }) }
            assertEquals(RemoteFailure.UnsupportedType, failure.reason)
            assertEquals(listOf(cleanupFailure), failure.suppressed.toList())
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.UnsupportedType), checkNotNull(queued).status)
            assertNull(fixture.service.capabilities(Unit))
        }
    }

    @Test
    fun aReporterFailureDoesNotStrandAnAlreadyQueuedServiceClose() {
        Host().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val failure = IllegalStateException("Definition failed.")
            var queued: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    queued = fixture.service.open(owner, Unit, UiDefinition { throw failure })
                    fixture.service.close()
                }
            }
            assertSame(failure, assertThrows(IllegalStateException::class.java) { fixture.service.open(owner, Unit, UiDefinition { Spacer() }) })
            assertTrue(checkNotNull(queued).status is RemoteSessionStatus.Closed)
            assertTrue(queued.uiSession.status is UiSessionStatus.Closed)
            assertNull(fixture.service.capabilities(Unit))
            assertThrows(IllegalStateException::class.java) { fixture.service.join(Unit) }
        }
    }

    @Test
    fun disconnectingOrReplacingFromAnOpenedListenerStopsTheRetiredTick() {
        listOf<(RemoteScreenService<Unit, Any>) -> Unit>(
            { it.disconnect(Unit) },
            { it.join(Unit) },
        ).forEach { retire ->
            Host().use { fixture ->
                fixture.listener = { event ->
                    if (event is RemoteLifecycleEvent.Opened) retire(fixture.service)
                }
                val handle = fixture.service.open(Any(), Unit, UiDefinition { Spacer() })
                val snapshot = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().single()
                fixture.send(RemoteMessage.ControlApplied(handle.identity, checkNotNull(snapshot.control).sequence))
                assertTrue(handle.uiSession.status is UiSessionStatus.Closed)
                assertTrue(fixture.outgoing.isEmpty())
                assertTrue(fixture.events.last() is RemoteLifecycleEvent.Disconnected)
            }
        }
    }

    /**
     * Independent ways a close listener retires its authenticated connection.
     */
    enum class Retirement { Service, Disconnect, Reconnect }

    /**
     * Authenticated packet route with explicit native-application acknowledgements.
     */
    private class Host(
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

        fun drain(): List<RemoteMessage> {
            service.tick()
            return buildList {
                while (outgoing.isNotEmpty()) {
                    val packet = RemotePacket.decode(outgoing.removeFirst()) as RemotePacket.Frame
                    client.receive(packet.bytes, 0)?.let(::add)
                }
            }
        }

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
}

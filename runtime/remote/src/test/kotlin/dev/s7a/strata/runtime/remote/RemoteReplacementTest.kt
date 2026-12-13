@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.remote

import dev.s7a.strata.component.Spacer
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.PlatformText
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiPresentation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies which pending screen survives replacement, withdrawal and callback failures.
 */
internal class RemoteReplacementTest {
    @Test
    fun openingAScreenFromAReplacementListenerKeepsOneForeground() {
        RemoteLifecycleHost().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            var newer: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    newer = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
                }
            }
            var evaluated = false
            val pending =
                fixture.service.open(
                    owner,
                    Unit,
                    UiDefinition {
                        evaluated = true
                        Spacer()
                    },
                )
            val latest = checkNotNull(newer)
            assertEquals(RemoteSessionStatus.Open, latest.status)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.Replaced), pending.status)
            assertFalse(evaluated)
            assertEquals(listOf(latest.identity), fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().map { it.session })
        }
    }

    @Test
    fun retiringThePendingOwnerInAReplacementListenerCancelsOnlyItsOpening() {
        RemoteLifecycleHost().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(Any(), Unit, UiDefinition { Spacer() })
            val hud = fixture.service.open(Any(), Unit, UiDefinition(presentation = UiPresentation.Hud) { Spacer() })
            fixture.drain()
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) fixture.service.ownerDisabled(owner)
            }
            var evaluations = 0
            val replacement =
                checkNotNull(
                    fixture.service.openOrNull(
                        owner,
                        Unit,
                        UiDefinition {
                            evaluations++
                            Spacer()
                        },
                    ),
                )
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.OwnerDisabled), replacement.status)
            assertEquals(0, evaluations)
            assertEquals(RemoteSessionStatus.Open, hud.status)
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().count { it.identity == replacement.identity })
            assertTrue(fixture.drain().none { it is RemoteMessage.Snapshot })
        }
    }

    @Test
    fun retiringAnOwnerCancelsItsQueuedOpeningBeforeReplacingAnUnrelatedScreen() {
        RemoteLifecycleHost().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(Any(), Unit, UiDefinition { Spacer() })
            var pending: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Opened) {
                    pending = fixture.service.open(owner, Unit, UiDefinition { error("Cancelled before evaluation") })
                    fixture.service.ownerDisabled(owner)
                }
            }
            val snapshot = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().single()
            fixture.send(RemoteMessage.ControlApplied(first.identity, checkNotNull(snapshot.control).sequence))
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.OwnerDisabled), checkNotNull(pending).status)
            assertEquals(RemoteSessionStatus.Open, first.status)
            assertTrue(fixture.drain().isEmpty())
        }
    }

    @Test
    fun replacingAConnectionCountsAsOneAdmittedTransitionEvenAtTheEventLimit() {
        RemoteLifecycleHost().use { fixture ->
            val first = fixture.service.open(Any(), Unit, UiDefinition { Spacer() })
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Opened) {
                    repeat(63) { fixture.service.ownerDisabled(Any()) }
                    fixture.service.join(Unit)
                }
            }
            val snapshot = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().single()
            fixture.send(RemoteMessage.ControlApplied(first.identity, checkNotNull(snapshot.control).sequence))
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.Disconnected), first.status)
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Disconnected>().size)
            fixture.service.enqueue(Unit, RemotePacket.encode(RemotePacket.Discovery))
            fixture.service.tick()
            assertTrue(fixture.outgoing.isNotEmpty())
        }
    }

    @Test
    fun aQueuedFailureDoesNotMaskTheListenerFailureOrAbandonShutdown() {
        RemoteLifecycleHost().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val failure = IllegalStateException("Opening listener failed")
            var queued: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Opened) {
                    val definition = UiDefinition(title = UiText.Platform(object : PlatformText {}), presentation = UiPresentation.Hud) { Spacer() }
                    queued = fixture.service.open(owner, Unit, definition)
                    fixture.service.close()
                    throw failure
                }
            }
            val snapshot = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().single()
            val thrown =
                assertThrows(IllegalStateException::class.java) {
                    fixture.send(RemoteMessage.ControlApplied(first.identity, checkNotNull(snapshot.control).sequence))
                }
            assertSame(failure, thrown)
            assertEquals(RemoteFailure.UnsupportedType, (thrown.suppressed.single() as RemoteProtocolException).reason)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.UnsupportedType), checkNotNull(queued).status)
            assertThrows(IllegalStateException::class.java) { fixture.service.join(Unit) }
        }
    }

    @Test
    fun aQueuedOpeningCannotOutliveAFailedReplacementListener() {
        RemoteLifecycleHost().use { fixture ->
            val owner = Any()
            val first = fixture.service.open(owner, Unit, UiDefinition { Spacer() })
            val failure = IllegalStateException("Failed replacement")
            var pending: RemoteScreenSession? = null
            fixture.listener = { event ->
                if (event is RemoteLifecycleEvent.Opened) {
                    pending = fixture.service.open(owner, Unit, UiDefinition { error("Unreachable") })
                } else if (event is RemoteLifecycleEvent.Closed && event.identity == first.identity) {
                    throw failure
                }
            }
            val snapshot = fixture.drain().filterIsInstance<RemoteMessage.Snapshot>().single()
            assertSame(
                failure,
                assertThrows(IllegalStateException::class.java) {
                    fixture.send(RemoteMessage.ControlApplied(first.identity, checkNotNull(snapshot.control).sequence))
                },
            )
            val handle = checkNotNull(pending)
            assertEquals(RemoteSessionStatus.Closed(RemoteFailure.HandlerFailed), handle.status)
            assertEquals(1, fixture.events.filterIsInstance<RemoteLifecycleEvent.Closed<Any>>().count { it.identity == handle.identity })
        }
    }
}

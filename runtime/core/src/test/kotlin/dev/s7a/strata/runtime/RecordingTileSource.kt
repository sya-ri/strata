@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.TiledImageLevel
import dev.s7a.strata.component.TiledImageSource
import dev.s7a.strata.component.TiledImageTile
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Records requests, publication races and exact per-tile subscription ownership for retained viewport tests.
 */
internal class RecordingTileSource(
    override var bounds: LongRect,
    override var levels: List<TiledImageLevel>,
    private val initial: (TiledImageTileId) -> TiledImageTile,
) : TiledImageSource {
    val requests: MutableList<TiledImageTileId> = ArrayList()
    val histories: MutableMap<TiledImageTileId, TileFrames> = LinkedHashMap()
    val events: MutableList<SourceEvent> = ArrayList()
    var beforeSubscribe: ((TiledImageTileId, TileFrames) -> Unit)? = null
    var activeSubscriptions: Int = 0
    var maximumActiveSubscriptions: Int = 0

    override fun tile(id: TiledImageTileId): StateSource<TiledImageTile> {
        require(id.level in levels.indices)
        requests.add(id)
        events.add(SourceEvent.Open(id))
        val history =
            histories.getOrPut(id) {
                TileFrames(
                    initial(id),
                    onSubscribe = {
                        activeSubscriptions += 1
                        maximumActiveSubscriptions = maxOf(maximumActiveSubscriptions, activeSubscriptions)
                    },
                    onClose = {
                        activeSubscriptions -= 1
                        events.add(SourceEvent.Close(id))
                    },
                )
            }
        history.beforeSubscribe = { beforeSubscribe?.invoke(id, history) }
        return history
    }

    /**
     * Retrieves an already requested history.
     */
    fun history(id: TiledImageTileId): TileFrames = checkNotNull(histories[id])

    /**
     * A revision history that can deliver publications during subscription or after release.
     */
    class TileFrames(
        initial: TiledImageTile,
        private val onSubscribe: () -> Unit,
        private val onClose: () -> Unit,
    ) : StateSource<TiledImageTile> {
        private val monitor = Any()
        private var snapshot = StateSnapshot(StateRevision(0L), initial)
        private val observers: MutableList<(StateSnapshot<TiledImageTile>) -> Unit> = ArrayList()
        var subscriptions: Int = 0
        var closes: Int = 0
        var beforeSubscribe: (() -> Unit)? = null

        override fun subscribe(observer: (StateSnapshot<TiledImageTile>) -> Unit): StateSubscription<TiledImageTile> {
            val initial =
                synchronized(monitor) {
                    observers.add(observer)
                    snapshot
                }
            subscriptions += 1
            onSubscribe()
            beforeSubscribe?.invoke()
            return StateSubscription(initial) {
                synchronized(monitor) { observers.remove(observer) }
                closes += 1
                onClose()
            }
        }

        /**
         * Sends the next revision to the current observers.
         */
        fun publish(tile: TiledImageTile) {
            val notification = notification(tile)
            notification.observers.forEach { observer -> observer(notification.snapshot) }
        }

        /**
         * Retains a callback snapshot until the test permits it to race a release.
         */
        fun publishAfterRelease(
            tile: TiledImageTile,
            callbackStarted: CountDownLatch,
            releaseCallback: CountDownLatch,
        ) {
            val notification = notification(tile)
            callbackStarted.countDown()
            check(releaseCallback.await(5, TimeUnit.SECONDS)) { "Raced tile callback was not released." }
            notification.observers.forEach { observer -> observer(notification.snapshot) }
        }

        private fun notification(tile: TiledImageTile): Notification =
            synchronized(monitor) {
                snapshot = StateSnapshot(StateRevision(Math.incrementExact(snapshot.revision.value)), tile)
                Notification(snapshot, observers.toList())
            }

        private data class Notification(
            val snapshot: StateSnapshot<TiledImageTile>,
            val observers: List<(StateSnapshot<TiledImageTile>) -> Unit>,
        )
    }

    /**
     * Orders source requests and observation release across the same generation.
     */
    sealed interface SourceEvent {
        /**
         * One request for a tile history.
         */
        data class Open(
            val id: TiledImageTileId,
        ) : SourceEvent

        /**
         * One observer released from a requested tile history.
         */
        data class Close(
            val id: TiledImageTileId,
        ) : SourceEvent
    }
}

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.component.TiledImage
import dev.s7a.strata.component.TiledImageCachePolicy
import dev.s7a.strata.component.TiledImageLevel
import dev.s7a.strata.component.TiledImageTile
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.runtime.RecordingTileSource.TileFrames
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks level selection, bounded observations, and recovery after unavailable tile revisions.
 */
internal class TiledImagePlanningTest : TiledImageFixture() {
    @Test
    fun aBadSourceGenerationCanBeReplacedWithoutClosingTheSession() {
        val level = TiledImageLevel(IntSize(8, 8), 1L)
        val size = IntSize(8, 8)
        val constraints = Constraints(maxWidth = 10, maxHeight = 10)
        val valid =
            RecordingTileSource(LongRect(0L, 0L, 8L, 8L), listOf(level)) {
                TiledImageTile.Ready(image(level.tilePixelSize, 0xFF123456.toInt()))
            }
        val invalid = RecordingTileSource(valid.bounds, listOf(level, level)) { error("Unusable grid") }
        val source = mutableStateOf(valid)
        val state = PanZoomState()
        UiSession(TestOwnerDispatcher()) {
            evaluateComponentTree { TiledImage(source.value, state, size) }
        }.use { session ->
            session.attach()
            val initial = session.frame(constraints)
            assertEquals(1, samples(initial).size)
            source.value = invalid
            val blank = session.frame(constraints)
            assertEquals(initial.size, blank.size)
            assertTrue(samples(blank).isEmpty())
            assertEquals(0, valid.activeSubscriptions)
            assertTrue(invalid.requests.isEmpty())
            source.value = valid
            assertEquals(1, samples(session.frame(constraints)).size)
        }
        assertEquals(0, valid.activeSubscriptions)
    }

    @Test
    fun sharedNavigationUsesLocalDestinationsAndPromotesTheNextViewport() {
        val level = TiledImageLevel(IntSize(8, 8), 1L)
        val source =
            RecordingTileSource(LongRect(0L, 0L, 8L, 8L), listOf(level)) {
                TiledImageTile.Ready(image(level.tilePixelSize, 0xFF123456.toInt()))
            }
        val navigation = PanZoomState()
        val size = IntSize(8, 8)
        session(source, navigation, size, policy(1)).use { first ->
            session(source, navigation, size, policy(1)).use { second ->
                first.attach()
                second.attach()
                val square = Constraints.fixed(8, 8)
                val wide = Constraints.fixed(24, 12)
                assertEquals(FloatRect(0f, 0f, 8f, 8f), samples(first.frame(square)).single().destination)
                assertEquals(FloatRect(6f, 0f, 18f, 12f), samples(second.frame(wide)).single().destination)
                assertEquals(size, navigation.metrics.viewportSize)
                assertEquals(2, source.activeSubscriptions)
                navigation.zoomTo(2.0)
                assertEquals(FloatRect(-4f, -4f, 12f, 12f), samples(first.frame(square)).single().destination)
                assertEquals(FloatRect(0f, -6f, 24f, 18f), samples(second.frame(wide)).single().destination)
                assertTrue(samples(first.frame(Constraints.fixed(0, 8))).isEmpty())
                assertEquals(1, source.activeSubscriptions)
                assertEquals(IntSize(24, 12), navigation.metrics.viewportSize)
                first.detach()
                navigation.reset()
                assertEquals(FloatRect(6f, 0f, 18f, 12f), samples(second.frame(wide)).single().destination)
                first.attach()
                assertEquals(FloatRect(0f, 0f, 8f, 8f), samples(first.frame(square)).single().destination)
            }
            assertEquals(size, navigation.metrics.viewportSize)
            assertEquals(1, source.activeSubscriptions)
        }
        assertEquals(0, source.activeSubscriptions)
    }

    @Test
    fun negativeTileRangesPaintRowMajorAndOneRevisionReplacesOnlyItsImage() {
        val level = TiledImageLevel(IntSize(8, 8), 1L)
        val source =
            RecordingTileSource(LongRect(-16L, -8L, 16L, 8L), listOf(level)) { id ->
                TiledImageTile.Ready(image(level.tilePixelSize, color(id)))
            }
        val session = session(source, PanZoomState(), IntSize(32, 16), policy(32))
        session.attach()

        val first = session.frame(Constraints.fixed(32, 16))
        val expectedIds =
            listOf(
                TiledImageTileId(0, -2L, -1L),
                TiledImageTileId(0, -1L, -1L),
                TiledImageTileId(0, 0L, -1L),
                TiledImageTileId(0, 1L, -1L),
                TiledImageTileId(0, -2L, 0L),
                TiledImageTileId(0, -1L, 0L),
                TiledImageTileId(0, 0L, 0L),
                TiledImageTileId(0, 1L, 0L),
            )
        assertEquals(expectedIds, source.requests)
        assertEquals(
            listOf(DrawCommand.PushClip(IntRect(0, 0, 32, 16)), DrawCommand.PopClip),
            first.drawCommands.filter { command -> command is DrawCommand.PushClip || command is DrawCommand.PopClip },
        )
        val firstSamples = samples(first)
        assertEquals(expectedIds.size, firstSamples.size)
        assertEquals(
            listOf(
                FloatRect(0.0f, 0.0f, 8.0f, 8.0f),
                FloatRect(8.0f, 0.0f, 16.0f, 8.0f),
                FloatRect(16.0f, 0.0f, 24.0f, 8.0f),
                FloatRect(24.0f, 0.0f, 32.0f, 8.0f),
                FloatRect(0.0f, 8.0f, 8.0f, 16.0f),
                FloatRect(8.0f, 8.0f, 16.0f, 16.0f),
                FloatRect(16.0f, 8.0f, 24.0f, 16.0f),
                FloatRect(24.0f, 8.0f, 32.0f, 16.0f),
            ),
            firstSamples.map(DrawCommand.SampledImage::destination),
        )
        assertTrue(firstSamples.all { sample -> sample.alphaCutoff == 0.0f })

        val changedId = expectedIds[2]
        val changedImage = image(level.tilePixelSize, 0xFFABCDEF.toInt())
        source.history(changedId).publish(TiledImageTile.Ready(changedImage))
        val secondSamples = samples(session.frame(Constraints.fixed(32, 16)))
        secondSamples.forEachIndexed { index, sample ->
            if (index == 2) {
                assertSame(changedImage, sample.image)
                assertNotSame(firstSamples[index].image, sample.image)
            } else {
                assertSame(firstSamples[index].image, sample.image)
            }
        }
        assertEquals(expectedIds, source.requests)
        session.close()
    }

    @Test
    fun lodBudgetSelectsCoarserTilesAndEmptyFineTilesUseFullCoarseToFineLayers() {
        val fine = TiledImageLevel(IntSize(8, 8), 1L)
        val coarse = TiledImageLevel(IntSize(8, 8), 2L)
        val fallbackImage = image(coarse.tilePixelSize, 0xFF336699.toInt())
        val fallbackSource =
            RecordingTileSource(LongRect(0L, 0L, 16L, 8L), listOf(fine, coarse)) { id ->
                if (id.level == 0) TiledImageTile.Empty else TiledImageTile.Ready(fallbackImage)
            }
        val fallbackSession = session(fallbackSource, PanZoomState(), IntSize(16, 8), policy(8))
        fallbackSession.attach()
        val fallbackSamples = samples(fallbackSession.frame(Constraints.fixed(16, 8)))

        assertEquals(
            listOf(TiledImageTileId(0, 0L, 0L), TiledImageTileId(0, 1L, 0L), TiledImageTileId(1, 0L, 0L)),
            fallbackSource.requests,
        )
        assertEquals(1, fallbackSamples.size)
        assertSame(fallbackImage, fallbackSamples.single().image)
        assertEquals(FloatRect(0.0f, 0.0f, 8.0f, 8.0f), fallbackSamples.single().source)
        assertEquals(FloatRect(0.0f, 0.0f, 16.0f, 16.0f), fallbackSamples.single().destination)

        val fineImage = image(fine.tilePixelSize, 0xFFCC8844.toInt())
        fallbackSource.history(TiledImageTileId(0, 1L, 0L)).publish(TiledImageTile.Ready(fineImage))
        val refinedSamples = samples(fallbackSession.frame(Constraints.fixed(16, 8)))
        assertEquals(2, refinedSamples.size)
        assertSame(fallbackImage, refinedSamples[0].image)
        assertSame(fineImage, refinedSamples[1].image)
        assertEquals(
            listOf(FloatRect(0.0f, 0.0f, 8.0f, 8.0f), FloatRect(0.0f, 0.0f, 8.0f, 8.0f)),
            refinedSamples.map(DrawCommand.SampledImage::source),
        )
        assertEquals(
            listOf(FloatRect(0.0f, 0.0f, 16.0f, 16.0f), FloatRect(8.0f, 0.0f, 16.0f, 8.0f)),
            refinedSamples.map(DrawCommand.SampledImage::destination),
        )
        fallbackSession.close()

        val budgetSource =
            RecordingTileSource(LongRect(0L, 0L, 64L, 64L), listOf(fine, coarse)) { id ->
                TiledImageTile.Ready(image(if (id.level == 0) fine.tilePixelSize else coarse.tilePixelSize, color(id)))
            }
        val byteBudget = TiledImageCachePolicy(maxEntries = 100, maxBytes = 4_096L, overscanTiles = 0)
        val budgetSession = session(budgetSource, PanZoomState(), IntSize(64, 64), byteBudget)
        budgetSession.attach()
        assertEquals(16, samples(budgetSession.frame(Constraints.fixed(64, 64))).size)
        assertEquals(16, budgetSource.requests.size)
        assertTrue(budgetSource.requests.all { id -> id.level == 1 })
        budgetSession.close()
    }

    @Test
    fun anOverBudgetWindowReleasesTilesAndCanZoomBackIntoBudget() {
        val fine = TiledImageLevel(IntSize(8, 8), 1L)
        val coarse = TiledImageLevel(IntSize(8, 8), 2L)
        val rejected =
            RecordingTileSource(LongRect(0L, 0L, 64L, 64L), listOf(fine, coarse)) { TiledImageTile.Empty }
        val navigation = PanZoomState()
        session(rejected, navigation, IntSize(64, 64), policy(3)).use { viewport ->
            viewport.attach()
            assertTrue(samples(viewport.frame(Constraints.fixed(64, 64))).isEmpty())
            assertTrue(rejected.requests.isEmpty())
            navigation.zoomTo(8.0)
            navigation.centerOn(DoubleOffset(20.0, 20.0))
            viewport.frame(Constraints.fixed(64, 64))
            assertEquals(2, rejected.activeSubscriptions)
            navigation.reset()
            viewport.frame(Constraints.fixed(64, 64))
            assertEquals(0, rejected.activeSubscriptions)
        }
    }

    @Test
    fun visibleFallbackTilesDoNotSpendTheSelectedLevelsOverscanMargin() {
        val fine = TiledImageLevel(IntSize(8, 8), 1L)
        val coarse = TiledImageLevel(IntSize(8, 8), 4L)
        val source =
            RecordingTileSource(LongRect(0L, 0L, 96L, 96L), listOf(fine, coarse)) { id ->
                val level = if (id.level == 0) fine else coarse
                TiledImageTile.Ready(image(level.tilePixelSize, color(id)))
            }
        val state = PanZoomState(initialCenter = DoubleOffset(44.0, 44.0), initialZoom = 12.0)
        val cachePolicy = TiledImageCachePolicy(maxEntries = 10, maxBytes = 2_560L, overscanTiles = 1)
        val session = session(source, state, IntSize(8, 8), cachePolicy)
        session.attach()

        val rendered = samples(session.frame(Constraints.fixed(8, 8)))

        assertEquals(2, rendered.size)
        assertEquals(10, source.requests.size)
        assertEquals(9, source.requests.count { id -> id.level == 0 })
        assertEquals(listOf(TiledImageTileId(1, 1L, 1L)), source.requests.filter { id -> id.level == 1 })
        assertTrue(source.maximumActiveSubscriptions <= cachePolicy.maxEntries)
        session.close()
        assertEquals(source.requests.size, source.histories.values.sumOf(TileFrames::closes))
    }

    @Test
    fun subscribeRaceWaitsForTheNextCutoffAndAnInvalidRevisionClearsOnlyItsTile() {
        val level = TiledImageLevel(IntSize(8, 8), 1L)
        val bounds = LongRect(0L, 0L, 16L, 8L)
        val source =
            RecordingTileSource(bounds, listOf(level)) { id ->
                TiledImageTile.Ready(image(level.tilePixelSize, color(id)))
            }
        val firstId = TiledImageTileId(0, 0L, 0L)
        val secondId = TiledImageTileId(0, 1L, 0L)
        val raced = image(level.tilePixelSize, 0xFF010203.toInt())
        source.beforeSubscribe = { id, history ->
            if (id == firstId) history.publish(TiledImageTile.Ready(raced))
        }
        val session = session(source, PanZoomState(), IntSize(16, 8), policy(4))
        session.attach()

        val initial = samples(session.frame(Constraints.fixed(16, 8)))
        assertTrue(initial[0].image !== raced)
        val afterRaceFrame = session.frame(Constraints.fixed(16, 8))
        val afterRace = samples(afterRaceFrame)
        assertSame(raced, afterRace[0].image)

        val firstNew = image(level.tilePixelSize, 0xFF112233.toInt())
        source.history(firstId).publish(TiledImageTile.Ready(firstNew))
        source.history(secondId).publish(TiledImageTile.Ready(image(IntSize(1, 1), 0xFF445566.toInt())))
        assertSame(raced, samples(afterRaceFrame)[0].image)
        val degraded = session.frame(Constraints.fixed(16, 8), FrameTime(1L))
        assertSame(firstNew, samples(degraded).single().image)
        assertSame(raced, samples(afterRaceFrame)[0].image)
        assertEquals(2, source.activeSubscriptions)
        source.history(secondId).publish(TiledImageTile.Ready(raced))
        val recovered = samples(session.frame(Constraints.fixed(16, 8), FrameTime(2L)))
        assertSame(raced, recovered[1].image)
        assertEquals(2, source.requests.size)
        session.close()
        assertEquals(1, source.history(firstId).closes)
        assertEquals(1, source.history(secondId).closes)
    }

    @Test
    fun aSingleTileBudgetDropsOverscanAndSkipsUnrepresentableDestinations() {
        val level = TiledImageLevel(IntSize(8, 8), 1L)
        val source =
            RecordingTileSource(LongRect(0L, 0L, 24L, 24L), listOf(level)) {
                TiledImageTile.Ready(image(IntSize(1, 1), 0))
            }
        val navigation = PanZoomState(initialZoom = 3.0, maximumZoom = Double.MAX_VALUE)
        session(source, navigation, IntSize(8, 8), TiledImageCachePolicy(maxEntries = 1)).use { viewport ->
            viewport.attach()
            val constraints = Constraints.fixed(8, 8)
            assertTrue(samples(viewport.frame(constraints)).isEmpty())
            val id = TiledImageTileId(0, 1L, 1L)
            assertEquals(listOf(id), source.requests)
            val ready = image(level.tilePixelSize, 0xFF123456.toInt())
            source.history(id).publish(TiledImageTile.Ready(ready))
            assertSame(ready, samples(viewport.frame(constraints)).single().image)
            navigation.zoomTo(Double.MAX_VALUE)
            assertTrue(samples(viewport.frame(constraints)).isEmpty())
            navigation.zoomTo(3.0)
            assertSame(ready, samples(viewport.frame(constraints)).single().image)
            assertEquals(1, source.requests.size)
        }
        assertEquals(0, source.activeSubscriptions)
    }
}

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata

import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.component.TiledImage
import dev.s7a.strata.component.TiledImageCachePolicy
import dev.s7a.strata.component.TiledImageLevel
import dev.s7a.strata.component.TiledImageScope
import dev.s7a.strata.component.TiledImageSource
import dev.s7a.strata.component.TiledImageTile
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.layout.SpacerElement
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.projection.StandardTiledImageProjections
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Verifies tiled-image value validation, source geometry admission, and callback-lifetime overlay scope behavior.
 */
internal class TiledImageContractTest {
    @Test
    fun tileLevelIdentifierAndCachePolicyRejectInvalidValues() {
        assertThrows(IllegalArgumentException::class.java) { TiledImageLevel(IntSize.Zero, 1L) }
        assertThrows(IllegalArgumentException::class.java) { TiledImageLevel(IntSize(1, 1), 0L) }
        assertThrows(ArithmeticException::class.java) { TiledImageLevel(IntSize(Int.MAX_VALUE, 1), Long.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { TiledImageTileId(-1, 0L, 0L) }
        assertThrows(IllegalArgumentException::class.java) { TiledImageCachePolicy(maxEntries = 0) }
        assertThrows(IllegalArgumentException::class.java) { TiledImageCachePolicy(maxBytes = 0L) }
        assertThrows(IllegalArgumentException::class.java) { TiledImageCachePolicy(overscanTiles = -1) }
        assertEquals(TiledImageCachePolicy(), TiledImageCachePolicy.Default)
    }

    @Test
    fun invalidSourceGeometryLeavesAnEmptyLocalAllocationAndCannotCrossTheWire() {
        val firstInexactInteger = 9_007_199_254_740_993L
        val size = IntSize(8, 8)
        val bounds = LongRect(0L, 0L, 24L, 24L)
        val invalid =
            listOf(
                source(LongRect.Zero, listOf(level())),
                source(bounds, emptyList()),
                source(bounds, listOf(level(), TiledImageLevel(IntSize(6, 6), 2L))),
                source(bounds, listOf(level(), level())),
                source(LongRect(firstInexactInteger, 0L, firstInexactInteger + 4L, 1L), listOf(level())),
                source(LongRect(Long.MIN_VALUE, 0L, Long.MIN_VALUE + 1_024L, 1L), listOf(level())),
            )
        for (bad in invalid) {
            val fallback = evaluateComponentTree { TiledImage(bad, PanZoomState(), size) }
            assertEquals(SpacerElement.TYPE, fallback.type)
            assertThrows(IllegalArgumentException::class.java) {
                StandardTiledImageProjections.validate(bad.bounds, bad.levels, size)
            }
        }
        val edge = LongRect(Long.MIN_VALUE, 0L, Long.MIN_VALUE + 4_096L, 1L)
        val odd = listOf(TiledImageLevel(IntSize(3, 3), 1L))
        assertEquals(SpacerElement.TYPE, evaluateComponentTree { TiledImage(source(edge, odd), PanZoomState(), size) }.type)
        assertThrows(ArithmeticException::class.java) { StandardTiledImageProjections.validate(edge, odd, size) }
        assertEquals(SpacerElement.TYPE, evaluateComponentTree { TiledImage(source(bounds, listOf(level())), PanZoomState(), IntSize.Zero) }.type)
    }

    @Test
    fun overlayPlacementModifierRejectsAnEscapedScope() {
        lateinit var escaped: TiledImageScope
        evaluateComponentTree {
            TiledImage(source(LongRect(0L, 0L, 8L, 8L), listOf(level())), PanZoomState(), IntSize(8, 8)) {
                escaped = this
            }
        }

        assertThrows(IllegalStateException::class.java) {
            with(escaped) {
                Modifier.atContentPosition(DoubleOffset.Zero)
            }
        }
    }

    private fun level(): TiledImageLevel = TiledImageLevel(IntSize(8, 8), 1L)

    private fun source(
        bounds: LongRect,
        levels: List<TiledImageLevel>,
    ): TiledImageSource =
        object : TiledImageSource {
            override val bounds: LongRect = bounds
            override val levels: List<TiledImageLevel> = levels

            override fun tile(id: TiledImageTileId): StateSource<TiledImageTile> =
                StateSource {
                    StateSubscription(StateSnapshot(StateRevision(0L), TiledImageTile.Empty)) {}
                }
        }
}

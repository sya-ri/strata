@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata

import dev.s7a.strata.component.PanZoomFit
import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Checks coordinate conversion before first measure and at both finite numeric limits.
 */
internal class PanZoomCoordinatesTest {
    @Test
    fun identityBecomesTheMeasuredTransformAndAllCoordinatesRemainFinite() {
        val state = PanZoomState(initialCenter = DoubleOffset(1.0, 1.0), minimumZoom = Double.MIN_VALUE, maximumZoom = Double.MAX_VALUE)
        val extreme = DoubleOffset(Double.MAX_VALUE, -Double.MAX_VALUE)
        assertFalse(state.metrics.geometryKnown)
        assertEquals(extreme, state.contentToLocal(extreme))
        assertEquals(extreme, state.localToContent(extreme))
        state.observe {}.use { origin ->
            state.updateGeometry(LongRect(0L, 0L, 2L, 2L), IntSize(8, 8), PanZoomFit.Contain, origin)
            assertTrue(state.metrics.geometryKnown)
            assertEquals(DoubleOffset(4.0, 4.0), state.contentToLocal(DoubleOffset(1.0, 1.0)))
            state.zoomTo(Double.MIN_VALUE, extreme)
            assertEquals(extreme, state.localToContent(extreme))
            state.zoomTo(Double.MAX_VALUE, extreme)
            assertEquals(Double.MAX_VALUE, state.metrics.scale)
            assertEquals(extreme, state.contentToLocal(extreme))
            assertEquals(DoubleOffset(2.0, 8.0 / Double.MAX_VALUE / 2.0), state.metrics.center)
            state.zoomBy(Double.MIN_VALUE, extreme)
            assertTrue(
                state.metrics.center.y
                    .isFinite(),
            )
        }
    }
}

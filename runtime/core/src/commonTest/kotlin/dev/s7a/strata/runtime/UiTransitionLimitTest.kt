@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.runtime.spi.RuntimeUiController
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiOperationResult
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.ui.UiRejection
import dev.s7a.strata.ui.UiSessionStatus
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Keeps synchronous transition feedback bounded without abandoning the installed native wrapper.
 */
internal class UiTransitionLimitTest {
    @Test
    fun excessFeedbackIsRejectedAndANewEventCanStillSwitch() {
        var closed = 0
        val results = mutableListOf<UiOperationResult>()
        var repeat = true
        lateinit var controls: RuntimeUiController
        controls =
            RuntimeUiController(
                UiPresentation.Screen,
                apply = { request ->
                    controls.applied(request.sequence)
                    if (repeat) results.add(controls.switch(opposite(request.presentation)))
                },
                close = { closed++ },
            )
        controls.start()
        assertEquals(64, results.size)
        assertEquals(63, results.count { it == UiOperationResult.Accepted })
        assertEquals(UiOperationResult.Rejected(UiRejection.Capacity), results.last())
        assertEquals(UiSessionStatus.Ready(UiRejection.Capacity), controls.status)
        assertEquals(UiPresentation.Hud, controls.presentation)
        assertEquals(0, closed)
        repeat = false
        assertEquals(UiOperationResult.Accepted, controls.switch(UiPresentation.Screen))
        assertEquals(UiPresentation.Screen, controls.presentation)
        assertEquals(UiSessionStatus.Ready(), controls.status)
        controls.close()
        controls.close()
        assertEquals(1, closed)
    }

    @Test
    fun rejectedFeedbackCannotBlockTheLastPendingAcknowledgement() {
        var submitted = 0L
        lateinit var controls: RuntimeUiController
        controls =
            RuntimeUiController(
                UiPresentation.Hud,
                apply = { request ->
                    submitted = request.sequence
                    controls.switch(opposite(request.presentation))
                },
                close = {},
            )
        controls.start()
        assertEquals(64L, submitted)
        assertEquals(UiSessionStatus.Opening, controls.status)
        controls.applied(submitted - 1)
        assertEquals(UiSessionStatus.Opening, controls.status)
        controls.applied(submitted)
        assertEquals(UiPresentation.Screen, controls.presentation)
        assertEquals(UiSessionStatus.Ready(), controls.status)
        controls.close()
    }

    private fun opposite(presentation: UiPresentation): UiPresentation = if (presentation == UiPresentation.Screen) UiPresentation.Hud else UiPresentation.Screen
}

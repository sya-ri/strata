@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.runtime.spi.RuntimeUiController
import dev.s7a.strata.screen.ScreenDefinitionUnavailableException
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.RuntimeExecutionOwner
import dev.s7a.strata.spi.UiPresenters
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiOpenResult
import dev.s7a.strata.ui.UiPresentation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Exercises local presenter admission independently of any native platform.
 */
internal class UiOpeningTest {
    @Test
    fun missingRuntimeAndWrongOwnerAllowOneRetryWithoutReplacingTheInstalledPresenter() {
        val definition = UiDefinition("Inventory", UiPresentation.Hud, hudOrder = 7) { error("evaluated during transfer") }
        assertEquals(UiOpenResult.RuntimeUnavailable, definition.tryOpen())
        val owner = RuntimeExecutionOwner()
        val controls = owner.run { RuntimeUiController(UiPresentation.Hud, apply = {}, close = {}) }
        var presented = 0
        val registration =
            owner.run {
                UiPresenters.install { offered ->
                    val payload = offered.transfer()
                    assertEquals(UiText.Literal("Inventory"), payload.title)
                    assertEquals(UiPresentation.Hud, payload.presentation)
                    assertEquals(7, payload.hudOrder)
                    assertNull(offered.transferOrNull())
                    presented++
                    controls
                }
            }
        registration.use {
            assertNull(UiPresenters.installOrNull { error("duplicate registration") })
            assertEquals(UiOpenResult.WrongOwner, definition.tryOpen())
            owner.run {
                assertEquals(UiOpenResult.Opened(controls), definition.tryOpen())
                assertEquals(UiOpenResult.DefinitionUnavailable, definition.tryOpen())
                val closed = UiDefinition {}
                closed.close()
                assertEquals(UiOpenResult.DefinitionUnavailable, closed.tryOpen())
            }
            assertEquals(1, presented)
        }
        owner.run { controls.close() }
    }

    @Test
    fun presenterFailuresCannotBeMistakenForDeclinedOwnership() {
        val definition = UiDefinition {}
        val failure = ScreenDefinitionUnavailableException("nested opening")
        UiPresenters
            .install {
                it.transfer()
                throw failure
            }.use {
                assertSame(failure, assertFailsWith<ScreenDefinitionUnavailableException> { definition.tryOpen() })
                assertEquals(UiOpenResult.DefinitionUnavailable, definition.tryOpen())
            }
    }
}

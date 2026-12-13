@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime

import dev.s7a.strata.action.ComponentActions
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.actionDispatcher
import dev.s7a.strata.runtime.spi.RuntimeUiController
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.ui.UiSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Precompiled consumers still call the original non-inline JVM descriptors.
 */
internal class LegacyComponentActionTest {
    @Test
    fun matchingErasedHandlersRemainCallableAcrossTheUpgrade() {
        val owner = Class.forName("dev.s7a.strata.modifier.ComponentActionExtensionsKt")
        val session = RuntimeUiController(UiPresentation.Screen, apply = {}, close = {})
        val values = mutableListOf<Int>()
        val callback: UiSession.(Int) -> Unit = { values.add(it) }
        for ((name, key) in listOf("onCycle" to ComponentActions.Cycle, "onSelectionChange" to ComponentActions.SelectionChange)) {
            val method = owner.getMethod(name, Modifier::class.java, Function2::class.java)
            val modifier = method.invoke(null, Modifier, callback) as Modifier
            modifier.actionDispatcher().dispatch(session, key, 5)
        }
        assertEquals(listOf(5, 5), values)
    }
}

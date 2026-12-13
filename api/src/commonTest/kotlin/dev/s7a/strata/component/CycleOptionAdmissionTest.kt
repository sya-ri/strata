@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.component

import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Dynamic options may disappear between loading, selecting and publishing.
 */
internal class CycleOptionAdmissionTest {
    @Test
    fun rejectsIncompleteSnapshotsAndStaleChoicesWithoutPublishing() {
        assertNull(CycleButtonState.createOrNull(emptyList<Int>()))
        assertNull(CycleButtonState.createOrNull(listOf(1, 1)))
        assertNull(CycleButtonState.createOrNull(listOf(1, 2), 3))
        val items = mutableListOf(1, 2)
        val state = assertNotNull(CycleButtonState.createOrNull(items))
        items.clear()
        val seen = mutableListOf<Int>()
        val subscription = state.observe { seen.add(it) }
        assertTrue(state.trySetValue(1))
        assertFalse(state.trySetValue(3))
        assertEquals(1, state.value)
        assertFailsWith<IllegalArgumentException> { state.value = 3 }
        assertTrue(state.trySetValue(2))
        assertEquals(listOf(2), seen)
        subscription.close()
    }

    @Test
    fun doesNotCatchApplicationArgumentFailures() {
        val failure = IllegalArgumentException("application")
        val source =
            object : AbstractList<Int>() {
                override val size: Int = 2

                override fun get(index: Int): Int = throw failure
            }
        assertSame(failure, assertFailsWith<IllegalArgumentException> { CycleButtonState.createOrNull(source, 1) })
        val state = assertNotNull(CycleButtonState.createOrNull(listOf(1, 2), 2))
        val subscription = state.observe { throw failure }
        assertSame(failure, assertFailsWith<IllegalArgumentException> { state.trySetValue(1) })
        assertEquals(1, state.value)
        subscription.close()
    }
}

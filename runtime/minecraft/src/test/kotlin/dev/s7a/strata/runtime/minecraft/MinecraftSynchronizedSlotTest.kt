@file:Suppress("DEPRECATION") // Compatibility overloads and regression coverage retain the deprecated screen entry points.

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.Slot
import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.component.Slots
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.scaleToFit
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.PlatformDrawCommand
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies synchronized Slot ownership, invalidation, command order, and input delegation without a loaded game.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class MinecraftSynchronizedSlotTest {
    @Test
    fun directNullableBindingAndHighlightStatesUpdateTheRealSlotWithoutReplacement() {
        val platform = FakePlatform()
        platform.binding.command = ItemCommand.First
        val binding = ReactiveTestSource<SlotBinding?>(null)
        val highlightable = ReactiveTestSource(false)
        var customItems = 0
        val definition =
            ScreenDefinition("reactive slot") {
                Slot(bind = binding, highlightable = highlightable) { customItems += 1 }
            }
        createMinecraftUiHost(definition, MinecraftProfileFixture.create(), platform).use { host ->
            host.attach()
            host.frame(IntSize(18, 18))
            host.dispatchPointer(PointerEvent.Move(IntOffset(2, 2)))
            binding.publish(Slots.playerInventory(7))
            highlightable.publish(true)
            val bound = host.frame(IntSize(18, 18))
            assertEquals(3, bound.drawCommands.size)
            highlightable.publish(false)
            assertEquals(1, host.frame(IntSize(18, 18)).drawCommands.size)
            highlightable.publish(true)
            assertEquals(3, host.frame(IntSize(18, 18)).drawCommands.size)
            assertSame(
                ItemCommand.First,
                bound.drawCommands
                    .filterIsInstance<DrawCommand.Platform>()
                    .single()
                    .command,
            )
            assertEquals(1, customItems)
            binding.publish(null)
            assertTrue(host.frame(IntSize(18, 18)).drawCommands.none { it is DrawCommand.Platform })
            assertEquals(2, customItems)
            assertEquals(1, platform.binding.closeCount)
        }
    }

    @Test
    fun expandedSlotsHighlightOnlyTheCenteredInteractiveAnchor() {
        val platform = FakePlatform()
        platform.binding.command = ItemCommand.First
        createHost(platform).use { host ->
            val viewport = IntSize(39, 35)
            host.attach()
            host.frame(viewport)
            for ((position, inside) in listOf(
                IntOffset(9, 8) to false,
                IntOffset(10, 8) to true,
                IntOffset(27, 25) to true,
                IntOffset(28, 25) to false,
                IntOffset(15, 26) to false,
            )) {
                host.dispatchPointer(PointerEvent.Move(position))
                val commands = host.frame(viewport).drawCommands
                assertEquals(if (inside) 3 else 1, commands.size, position.toString())
                val press = PointerEvent.Press(position, PointerButton.Primary)
                assertSame(if (inside) InputResult.Consumed else InputResult.Ignored, host.dispatchPointer(press))
                host.dispatchPointer(PointerEvent.Release(position, PointerButton.Primary))
            }
        }
    }

    @Test
    fun synchronizedSlotRefreshesAndKeepsPlatformDrawingBetweenHighlightLayers() {
        val platform = FakePlatform()
        platform.binding.command = ItemCommand.First
        val host = createHost(platform)
        assertNull(platform.requestedBinding)
        host.attach()

        val initial = host.frame(IntSize(18, 18))
        val initialItem = initial.drawCommands.single() as DrawCommand.Platform
        assertSame(ItemCommand.First, initialItem.command)
        assertEquals(IntRect(1, 1, 17, 17), initialItem.bounds)
        assertEquals(1, platform.refreshCount)

        assertSame(InputResult.Ignored, host.dispatchPointer(PointerEvent.Move(IntOffset(2, 2))))
        val hovered = host.frame(IntSize(18, 18))
        assertEquals(3, hovered.drawCommands.size)
        assertTrue(hovered.drawCommands.first() is DrawCommand.BlitImage)
        assertSame(ItemCommand.First, (hovered.drawCommands[1] as DrawCommand.Platform).command)
        assertTrue(hovered.drawCommands.last() is DrawCommand.BlitImage)

        platform.binding.command = ItemCommand.Second
        platform.binding.changed = true
        val changed = host.frame(IntSize(18, 18))
        assertSame(ItemCommand.Second, (changed.drawCommands[1] as DrawCommand.Platform).command)
        assertEquals(3, platform.refreshCount)

        platform.binding.command = null
        platform.binding.changed = true
        val empty = host.frame(IntSize(18, 18))
        assertEquals(2, empty.drawCommands.size)
        assertTrue(empty.drawCommands.all { command -> command is DrawCommand.BlitImage })

        host.close()
        assertTrue(platform.closed)
        assertEquals(1, platform.inventorySlotCount)
        assertEquals(1, platform.binding.closeCount)
        assertNull(platform.binding.observer)
    }

    @Test
    fun synchronizedSlotNeedsANativeAnchorAndPlatformToDelegateInput() {
        val platform = FakePlatform()
        val host = createHost(platform)
        host.attach()
        host.frame(IntSize(18, 18))
        val press = PointerEvent.Press(IntOffset(4, 5), PointerButton.Primary)
        platform.binding.command = ItemCommand.First
        assertTrue(host.frame(IntSize(17, 18)).drawCommands.none { it is DrawCommand.Platform })
        assertSame(InputResult.Ignored, host.dispatchPointer(press))
        assertNull(platform.binding.lastEvent)
        assertTrue(host.frame(IntSize(18, 18)).drawCommands.any { it is DrawCommand.Platform })
        assertSame(InputResult.Consumed, host.dispatchPointer(press))
        assertSame(press, platform.binding.lastEvent)
        assertEquals(1, platform.inventorySlotCount)
        host.close()

        val portable =
            createMinecraftUiHost(
                ScreenDefinition("portable") { Slot(bind = Slots.playerInventory(0)) },
                MinecraftProfileFixture.create(),
            )
        portable.attach()
        assertTrue(portable.frame(IntSize(18, 18)).drawCommands.isEmpty())
        assertSame(InputResult.Ignored, portable.dispatchPointer(press))
        portable.close()
    }

    @Test
    fun availabilityChangesRetireThePresentedItemHoverAndInputWithoutReplacingTheBinding() {
        val platform = FakePlatform()
        val binding = platform.binding
        binding.available = false
        binding.command = ItemCommand.First
        val size = IntSize(18, 18)
        val pos = IntOffset(3, 4)
        val press = PointerEvent.Press(pos, PointerButton.Primary)
        createHost(platform).use { host ->
            host.attach()
            host.frame(size)
            host.dispatchPointer(PointerEvent.Move(pos))
            assertTrue(host.frame(size).drawCommands.isEmpty())
            assertSame(InputResult.Ignored, host.dispatchPointer(press))
            assertNull(binding.lastEvent)
            binding.available = true
            binding.changed = true
            assertTrue(host.frame(size).drawCommands.any { it is DrawCommand.Platform })
            assertSame(InputResult.Consumed, host.dispatchPointer(press))
            binding.available = false
            binding.changed = true
            assertTrue(host.frame(size).drawCommands.isEmpty())
            assertSame(InputResult.Ignored, host.dispatchPointer(press))
        }
        assertEquals(1, platform.inventorySlotCount)
        assertEquals(1, binding.closeCount)
        assertNull(binding.observer)
    }

    @Test
    fun unavailableLegacyLookupRetriesOnReevaluationAndNeverHidesObserverFailures() {
        val delegate = FakePlatform()
        val enabled = mutableStateOf(false)
        val platform =
            object : MinecraftUiPlatform by delegate {
                override fun inventorySlot(binding: SlotBinding): MinecraftInventorySlotBinding {
                    require(enabled.value) { "Unavailable slot" }
                    return delegate.inventorySlot(binding)
                }
            }
        val definition = ScreenDefinition("Missing slot") { Slot(bind = Slots.playerInventory(7), highlightable = enabled.value) }
        val size = IntSize(18, 18)
        createMinecraftUiHost(definition, MinecraftProfileFixture.create(), platform).use { host ->
            host.attach()
            assertTrue(host.frame(size).drawCommands.isEmpty())
            delegate.binding.command = ItemCommand.First
            enabled.value = true
            assertTrue(host.frame(size).drawCommands.any { it is DrawCommand.Platform })
        }
        assertEquals(1, delegate.binding.closeCount)
        val failure = IllegalArgumentException("observer")
        val invalid = FakePlatform(binding = FakeBinding(observeFailure = failure))
        assertSame(failure, assertThrows(IllegalArgumentException::class.java) { createHost(invalid).attach() })
        assertEquals(1, invalid.binding.closeCount)
    }

    @Test
    fun transformedInventorySlotsCannotForwardInvisibleClicksAndResumeAtNativeScale() {
        val platform = FakePlatform()
        val size = IntSize(18, 18)
        val host =
            createMinecraftUiHost(
                ScreenDefinition("scaled") {
                    Slot(bind = Slots.playerInventory(7), modifier = Modifier.scaleToFit(size, allowUpscaling = true))
                },
                MinecraftProfileFixture.create(),
                platform,
            )
        host.attach()
        platform.binding.command = ItemCommand.First
        val press = PointerEvent.Press(IntOffset(4, 5), PointerButton.Primary)
        for (extent in listOf(9, 36)) {
            assertTrue(host.frame(IntSize(extent, extent)).drawCommands.none { it is DrawCommand.Platform })
            assertSame(InputResult.Ignored, host.dispatchPointer(press))
            assertNull(platform.binding.lastEvent)
        }
        assertTrue(host.frame(size).drawCommands.any { it is DrawCommand.Platform })
        assertSame(InputResult.Consumed, host.dispatchPointer(press))
        assertSame(press, platform.binding.lastEvent)
        host.close()
        assertEquals(1, platform.binding.closeCount)
    }

    @Test
    fun slotLocatorsAreTypedImmutableValuesAndActiveMenuBindingsReachThePlatform() {
        val player = Slots.playerInventory(7)
        assertEquals(player, Slots.playerInventory(7))
        assertSame(SlotBinding.Source.PlayerInventory, player.source)
        assertEquals(7, player.index)

        val container = Slots.container(2)
        assertEquals(container, Slots.container(2))
        assertSame(SlotBinding.Source.Container, container.source)
        assertEquals(2, container.index)

        val active = Slots.activeMenu(3)
        assertEquals(active, Slots.activeMenu(3))
        assertSame(SlotBinding.Source.ActiveMenu, active.source)
        assertEquals(3, active.index)
        assertThrows(IllegalArgumentException::class.java) { Slots.playerInventory(-1) }
        assertThrows(IllegalArgumentException::class.java) { Slots.container(-1) }
        assertThrows(IllegalArgumentException::class.java) { Slots.activeMenu(-1) }

        val platform = FakePlatform(active)
        val host = createHost(platform, active)
        host.attach()
        host.frame(IntSize(18, 18))
        host.close()
        assertEquals(active, platform.requestedBinding)
    }

    @Test
    fun platformRefreshAndCloseFailuresPreserveIdentityAndReleaseOnce() {
        val refreshFailure = IllegalStateException("refresh")
        val cleanupFailure = IllegalStateException("cleanup")
        val failingRefresh = FakePlatform(refreshFailure = refreshFailure, closeFailure = cleanupFailure)
        val refreshHost = createHost(failingRefresh)
        refreshHost.attach()

        val thrown = assertThrows(IllegalStateException::class.java) { refreshHost.frame(IntSize(18, 18)) }
        assertSame(refreshFailure, thrown)
        assertEquals(listOf(cleanupFailure), thrown.suppressed.toList())
        assertEquals(1, failingRefresh.closeCount)
        refreshHost.close()
        assertEquals(1, failingRefresh.closeCount)

        val closeFailure = IllegalStateException("close")
        val failingClose = FakePlatform(closeFailure = closeFailure)
        val closeHost = createHost(failingClose)
        val closeThrown = assertThrows(IllegalStateException::class.java) { closeHost.close() }
        assertSame(closeFailure, closeThrown)
        assertEquals(1, failingClose.closeCount)
        closeHost.close()
        assertEquals(1, failingClose.closeCount)
    }

    @Test
    fun failedObserverAcquisitionPreservesItsFailureWhenBindingCloseAlsoFails() {
        for (sameFailure in listOf(false, true)) {
            val primary = IllegalStateException("observe")
            val cleanup = if (sameFailure) primary else IllegalArgumentException("binding")
            val binding = FakeBinding(observeFailure = primary, closeFailure = cleanup)
            val platform = FakePlatform(binding = binding)
            val host = createHost(platform)
            val thrown = assertThrows(IllegalStateException::class.java) { host.attach() }
            assertSame(primary, thrown)
            assertEquals(if (sameFailure) emptyList() else listOf(cleanup), thrown.suppressed.toList())
            assertEquals(1, binding.closeCount)
            assertNull(binding.observer)
            host.close()
        }
    }

    private fun createHost(
        platform: FakePlatform,
        binding: SlotBinding = Slots.playerInventory(7),
    ): MinecraftUiHost =
        createMinecraftUiHost(
            ScreenDefinition("inventory") { Slot(bind = binding) },
            MinecraftProfileFixture.create(),
            platform,
        )

    private enum class ItemCommand : PlatformDrawCommand {
        First,
        Second,
    }

    private class FakePlatform(
        private val expectedBinding: SlotBinding = Slots.playerInventory(7),
        private val refreshFailure: Throwable? = null,
        private val closeFailure: Throwable? = null,
        val binding: FakeBinding = FakeBinding(),
    ) : MinecraftUiPlatform {
        var refreshCount = 0
        var inventorySlotCount = 0
        var closeCount = 0
        var closed = false
        var requestedBinding: SlotBinding? = null

        override fun inventorySlot(binding: SlotBinding): MinecraftInventorySlotBinding {
            assertEquals(expectedBinding, binding)
            inventorySlotCount += 1
            requestedBinding = binding
            return this.binding
        }

        override fun image(resource: ResourceId): DrawImage = throw UnsupportedOperationException("This Slot fixture does not resolve images: $resource")

        override fun playerSkin(source: PlayerSkinSource): MinecraftPlayerSkinBinding = throw UnsupportedOperationException("This Slot fixture does not resolve player skins: $source")

        override fun refresh() {
            check(closed.not())
            refreshCount += 1
            binding.refresh()
            refreshFailure?.let { throw it }
        }

        override fun close() {
            if (closed) return
            closed = true
            closeCount += 1
            binding.observer = null
            closeFailure?.let { throw it }
        }
    }

    private class FakeBinding(
        private val observeFailure: Throwable? = null,
        private val closeFailure: Throwable? = null,
    ) : MinecraftInventorySlotBinding {
        override var available: Boolean = true
        var command: PlatformDrawCommand? = null
        var observer: (() -> Unit)? = null
        var changed = false
        var lastEvent: PointerEvent? = null
        var closeCount = 0

        override fun drawCommand(): PlatformDrawCommand? = command

        override fun observe(observer: () -> Unit): AutoCloseable {
            check(this.observer == null)
            this.observer = observer
            observeFailure?.let { throw it }
            return AutoCloseable {
                if (this.observer === observer) this.observer = null
            }
        }

        override fun dispatchPointer(event: PointerEvent): InputResult {
            lastEvent = event
            return if (event is PointerEvent.Press) InputResult.Consumed else InputResult.Ignored
        }

        override fun close() {
            if (closeCount != 0) return
            closeCount += 1
            observer = null
            closeFailure?.let { throw it }
        }

        fun refresh() {
            if (changed) {
                changed = false
                observer?.invoke()
            }
        }
    }
}

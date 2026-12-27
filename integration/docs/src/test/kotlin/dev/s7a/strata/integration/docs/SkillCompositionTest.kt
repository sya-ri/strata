package dev.s7a.strata.integration.docs

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.component.Slots
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.integration.docs.skill.connectionScreen
import dev.s7a.strata.integration.docs.skill.openConfirmationScreen
import dev.s7a.strata.integration.docs.skill.openMenu
import dev.s7a.strata.integration.docs.skill.powerScreen
import dev.s7a.strata.integration.docs.skill.reactiveScreen
import dev.s7a.strata.integration.docs.skill.storageScreen
import dev.s7a.strata.integration.minecraft.fabric.createIndustrialScreenDefinition
import dev.s7a.strata.integration.minecraft.fabric.createProgressScreenDefinition
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.PlatformDrawCommand
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.minecraft.MinecraftInventorySlotBinding
import dev.s7a.strata.runtime.minecraft.MinecraftPlayerSkinBinding
import dev.s7a.strata.runtime.minecraft.MinecraftUiHost
import dev.s7a.strata.runtime.minecraft.MinecraftUiPlatform
import dev.s7a.strata.runtime.minecraft.createMinecraftUiHost
import dev.s7a.strata.runtime.minecraft.font.lwjgl.LwjglMinecraftFontBackendFactory
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.runtime.spi.RuntimeUiFrame
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.UiPresenters
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.math.abs

/**
 * Exercises compiled API-only documentation compositions through the CPU runtime and actual input dispatch.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class SkillCompositionTest {
    @TempDir
    lateinit var temporary: Path

    @Test
    fun sharedPanelComposesIndependentContentAndClampsOnlyGaugeGeometry() {
        val profile = ShowcaseMinecraftAssetFixture(temporary).assets().profile
        for ((stored, fillWidth, connected) in listOf(Triple(25, 19, false), Triple(150, 76, true))) {
            val definition =
                UiDefinition("Panels") {
                    Column {
                        powerScreen(stored, 100)
                        connectionScreen(connected)
                    }
                }
            createMinecraftUiHost(definition, profile, fontBackend = LwjglMinecraftFontBackendFactory).use { host ->
                host.attach()
                val frame = host.frame(IntSize(320, 240))
                assertTrue(frame.hasLabel("Power"))
                assertTrue(frame.hasLabel("$stored / 100 E"))
                assertTrue(frame.hasLabel("Connection"))
                assertTrue(frame.hasLabel(if (connected) "Connected" else "Disconnected"))
                val fill = frame.drawCommands.filterIsInstance<DrawCommand.FillRectangle>().single { it.color.value == 0xFF20C7DF.toInt() }
                assertEquals(fillWidth, fill.bounds.width)
                assertEquals(6, fill.bounds.height)
            }
        }
    }

    @Test
    fun reactiveControlsApplySourceChangesAndReleaseEveryObservation() {
        val clock = SkillTestSource("09:00")
        val sending = SkillTestSource(false)
        val loading = SkillTestSource(false)
        val history = SkillTestSource(listOf("First"))
        val draft = TextAreaState("draft")
        var sends = 0
        val profile = ShowcaseMinecraftAssetFixture(temporary).assets().profile
        val definition = reactiveScreen(clock, sending, loading, history, draft) { sends++ }
        createMinecraftUiHost(definition, profile, fontBackend = LwjglMinecraftFontBackendFactory).use { host ->
            host.attach()
            activate(host, host.frame(IntSize(320, 240)), "Send")
            assertEquals(1, sends)
            sending.publish(true)
            clock.publish("09:01")
            loading.publish(true)
            history.publish(listOf("Updated"))
            val frame = host.frame(IntSize(320, 240))
            assertTrue(frame.hasLabel("09:01"))
            assertTrue(frame.hasLabel("Loading..."))
            assertTrue(frame.hasLabel("Updated"))
            assertEquals("draft", draft.value)
            activate(host, frame, "Sending...")
            assertEquals(1, sends)
            for (source in listOf(clock, sending, loading, history)) assertTrue(0 < source.activeSubscriptions)
        }
        for (source in listOf(clock, sending, loading, history)) assertEquals(0, source.activeSubscriptions)
    }

    @Test
    fun storageLayoutBindsTheDocumentedInventoryAndDispatchesDone() {
        val assets = ShowcaseMinecraftAssetFixture(temporary).assets()
        var done = 0
        InventoryPlatform(assets).use { platform ->
            createMinecraftUiHost(storageScreen { done++ }, assets.profile, platform, LwjglMinecraftFontBackendFactory).use { host ->
                host.attach()
                val frame = host.frame(IntSize(320, 240))
                assertEquals(List(9, Slots::playerInventory), platform.requested)
                assertTrue(frame.hasLabel("Oak chest"))
                activate(host, frame, "Done")
                assertEquals(1, done)
            }
            assertEquals(9, platform.released)
            assertEquals(0, platform.activeSubscriptions)
            assertTrue(platform.closed)
        }
    }

    @Test
    fun machineWellsFollowTheBoundSlotsAndKeepTheReserveApartFromTheFlow() {
        val assets = ShowcaseMinecraftAssetFixture(temporary).assets()
        val platform = InventoryPlatform(assets)
        val expected =
            buildList {
                add(Slots.container(0))
                add(Slots.container(1))
                (9..35).mapTo(this, Slots::playerInventory)
                (0..8).mapTo(this, Slots::playerInventory)
            }
        createMinecraftUiHost(createIndustrialScreenDefinition(), assets.profile, platform, LwjglMinecraftFontBackendFactory).use { host ->
            host.attach()
            for (size in listOf(IntSize(320, 180), IntSize(357, 241))) {
                val frame = host.frame(size)
                assertEquals(expected, platform.requested)
                val wells = frame.placements(assets.image(ShowcaseGuiAsset.SlotWell.id))
                assertEquals(expected.size, wells.distinct().size)
                assertTrue(wells.all { it.size == IntSize(18, 18) })
                val machine = frame.placements(assets.image(ShowcaseGuiAsset.CoalGenerator.id)).single()
                assertEquals(IntSize(32, 32), machine.size)
                val arrows = frame.placements(assets.image(ShowcaseGuiAsset.PowerSymbols.id))
                assertEquals(2, arrows.size)
                assertTrue(wells.first().right <= arrows.first().left && arrows.first().right <= machine.left)
                assertTrue(machine.right <= arrows.last().left && arrows.last().right <= wells[1].left)
                arrows.zip(wells).forEach { (arrow, well) ->
                    assertTrue(abs(well.top + well.bottom - arrow.top - arrow.bottom) <= 1)
                }
                val gauge = frame.semantics.single { it.semantics.role == SemanticsRole.ProgressBar }.bounds
                val reserve = frame.semantics.single { it.semantics.label == UiText.Literal("Stored energy") }
                assertEquals(UiText.Literal("3,072 / 4,096 E"), reserve.semantics.value)
                assertEquals(machine.left, gauge.left)
                assertEquals(machine.right, gauge.right)
                assertEquals(gauge, reserve.bounds)
                assertTrue(machine.bottom <= gauge.top && gauge.bottom <= wells[2].top)
            }
        }
        assertEquals(expected.size, platform.released)
        assertEquals(0, platform.activeSubscriptions)
    }

    @Test
    fun milestonesKeepCompletionWithEachFrameAndLeaveDoneClearOfTheWindow() {
        val assets = ShowcaseMinecraftAssetFixture(temporary).assets()
        val platform = InventoryPlatform(assets)
        createMinecraftUiHost(createProgressScreenDefinition(), assets.profile, platform, LwjglMinecraftFontBackendFactory).use { host ->
            host.attach()
            val size = IntSize(320, 180)
            val frame = host.frame(size)
            val window = frame.placements(assets.image(ShowcaseGuiAsset.AdvancementWindow.id)).single()
            val marks = frame.placements(assets.image(ShowcaseGuiAsset.PowerSymbols.id))
            assertEquals(List(3) { IntSize(16, 16) }, marks.map { it.size })
            val obtained = frame.placements(assets.image(ShowcaseGuiAsset.AdvancementObtained.id))
            val remaining = frame.placements(assets.image(ShowcaseGuiAsset.AdvancementUnobtained.id))
            assertEquals(2, obtained.size)
            assertEquals(1, remaining.size)
            val goals = listOf("Generator", "Battery", "Automation")
            (obtained + remaining).forEachIndexed { index, node ->
                val mark = marks[index]
                assertEquals(node.left + node.right, mark.left + mark.right)
                assertEquals(node.top + node.bottom, mark.top + mark.bottom)
                val label = frame.semantics.single { it.semantics.label == UiText.Literal(goals[index]) && it.semantics.role == SemanticsRole.Text }
                assertTrue(node.bottom < label.bounds.top)
                assertTrue(abs(node.left + node.right - label.bounds.left - label.bounds.right) <= 1)
                val status = frame.semantics.single { it.bounds == node && it.semantics.value != null }
                assertEquals(UiText.Literal(goals[index]), status.semantics.label)
                assertEquals(UiText.Literal(if (node in obtained) "Completed" else "Incomplete"), status.semantics.value)
                assertTrue(status.semantics.disabled.not())
            }
            val done = frame.semantics.single { it.semantics.role == SemanticsRole.Button }.bounds
            assertTrue(window.bottom < done.top && done.bottom <= size.height)
            press(host, frame, "Done")
            assertThrows(IllegalStateException::class.java) { host.frame(size) }
        }
    }

    private fun RuntimeUiFrame.placements(image: DrawImage): List<IntRect> =
        drawCommands.mapNotNull { command ->
            when (command) {
                is DrawCommand.BlitImage -> {
                    command.destination.takeIf { command.image === image }
                }

                is DrawCommand.SampledImage -> {
                    if (command.image !== image) return@mapNotNull null
                    val rect = command.destination
                    IntRect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
                }

                else -> {
                    null
                }
            }
        }

    @Test
    fun readmeMenuClosesOnEnterOrClick() {
        withScreen(::openMenu) { host ->
            val frame = host.frame(IntSize(320, 180))
            val initial = frame.semantics.single { it.owner?.focused == true }
            assertEquals(UiText.Literal("Back to game"), initial.semantics.label)
            host.dispatchKeyboard(KeyboardEvent.Press(KeyCode.Enter, 0))
            assertThrows(IllegalStateException::class.java) { host.frame(IntSize(320, 180)) }
        }
        withScreen(::openMenu) { host ->
            val viewport = IntSize(240, 135)
            press(host, host.frame(viewport), "Back to game")
            assertThrows(IllegalStateException::class.java) { host.frame(viewport) }
        }
    }

    @Test
    fun confirmationOffersItsDefinitionToTheInstalledPresenterAndInvokesItsAction() {
        var confirmed = 0
        withScreen({ openConfirmationScreen { confirmed++ } }) { host ->
            assertEquals(UiText.Literal("Walk to camp?"), host.title)
            val frame = host.frame(IntSize(320, 180))
            assertTrue(frame.hasLabel("Your boat will stay at the dock."))
            val initial = frame.semantics.single { it.owner?.focused == true }
            assertEquals(UiText.Literal("Stay here"), initial.semantics.label)
            assertEquals(0, confirmed)
            press(host, frame, "Walk to camp")
            assertEquals(1, confirmed)
            assertThrows(IllegalStateException::class.java) { host.frame(IntSize(320, 180)) }
        }
    }

    private fun withScreen(
        open: () -> Unit,
        verify: (MinecraftUiHost) -> Unit,
    ) {
        val offered = ArrayList<UiDefinition>()
        val rejection = IllegalStateException("Capture before ownership transfer")
        UiPresenters
            .install { definition ->
                offered.add(definition)
                throw rejection
            }.use {
                assertSame(rejection, assertThrows(IllegalStateException::class.java) { open() })
            }
        offered.single().use { definition ->
            val profile = ShowcaseMinecraftAssetFixture(temporary).assets().profile
            createMinecraftUiHost(definition, profile, fontBackend = LwjglMinecraftFontBackendFactory).use { host ->
                host.attach()
                verify(host)
            }
        }
    }

    private fun RuntimeUiFrame.hasLabel(label: String): Boolean = semantics.any { it.semantics.label == UiText.Literal(label) }

    private fun activate(
        host: MinecraftUiHost,
        frame: RuntimeUiFrame,
        label: String,
    ) {
        val point = press(host, frame, label)
        host.dispatchPointer(PointerEvent.Release(point, PointerButton.Primary))
    }

    private fun press(
        host: MinecraftUiHost,
        frame: RuntimeUiFrame,
        label: String,
    ): IntOffset {
        val button = frame.semantics.single { it.semantics.role == SemanticsRole.Button && it.semantics.label == UiText.Literal(label) }
        val point = IntOffset(button.bounds.left + button.bounds.width / 2, button.bounds.top + button.bounds.height / 2)
        host.dispatchPointer(PointerEvent.Press(point, PointerButton.Primary))
        return point
    }

    /**
     * Owns fixed empty inventory bindings and original CPU images; it deliberately supplies no player-skin service.
     */
    private class InventoryPlatform(
        private val assets: ShowcaseMinecraftAssets,
    ) : MinecraftUiPlatform {
        val requested = ArrayList<SlotBinding>()
        var released = 0
        var activeSubscriptions = 0
        var closed = false
        private val bindings = ArrayList<MinecraftInventorySlotBinding>()

        override fun inventorySlot(binding: SlotBinding): MinecraftInventorySlotBinding {
            check(closed.not())
            requested.add(binding)
            return object : MinecraftInventorySlotBinding {
                private var closed = false
                private var observer: (() -> Unit)? = null

                override fun drawCommand(): PlatformDrawCommand? {
                    check(closed.not())
                    return null
                }

                override fun observe(observer: () -> Unit): AutoCloseable {
                    check(closed.not() && this.observer == null)
                    this.observer = observer
                    activeSubscriptions++
                    return AutoCloseable {
                        if (this.observer === observer) {
                            this.observer = null
                            activeSubscriptions--
                        }
                    }
                }

                override fun dispatchPointer(event: PointerEvent): InputResult {
                    check(closed.not())
                    return InputResult.Ignored
                }

                override fun close() {
                    if (closed) return
                    closed = true
                    if (observer != null) activeSubscriptions--
                    observer = null
                    released++
                }
            }.also(bindings::add)
        }

        override fun image(resource: ResourceId): DrawImage {
            check(closed.not())
            return assets.image(resource)
        }

        override fun playerSkin(source: PlayerSkinSource): MinecraftPlayerSkinBinding = error("This storage fixture does not request player skins: $source")

        override fun refresh() {
            check(closed.not())
        }

        override fun close() {
            if (closed) return
            closed = true
            bindings.forEach(MinecraftInventorySlotBinding::close)
            bindings.clear()
        }
    }
}

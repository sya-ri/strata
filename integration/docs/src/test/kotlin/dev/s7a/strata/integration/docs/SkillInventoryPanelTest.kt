package dev.s7a.strata.integration.docs

import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.integration.docs.skill.storageSummary
import dev.s7a.strata.runtime.headless.HeadlessImage
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.runtime.minecraft.createMinecraftUiHost
import dev.s7a.strata.runtime.minecraft.font.lwjgl.LwjglMinecraftFontBackendFactory
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.math.abs

/**
 * Checks the pixels and activation of the API-only window recipe independently of a game installation.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class SkillInventoryPanelTest {
    @TempDir
    lateinit var temporary: Path

    @Test
    fun frameKeepsItsJoinsAndDoesNotPaintTheSurroundingWorld() {
        val profile = ShowcaseMinecraftAssetFixture(temporary).assets().profile
        createMinecraftUiHost(storageSummary {}, profile, fontBackend = LwjglMinecraftFontBackendFactory).use { host ->
            host.attach()
            for (size in listOf(IntSize(240, 160), IntSize(317, 189), IntSize(480, 320))) {
                val frame = host.frame(size)
                val bounds = frame.semantics.map { it.bounds }
                val panel =
                    IntRect(
                        bounds.minOf { it.left } - 8,
                        bounds.minOf { it.top } - 8,
                        bounds.maxOf { it.right } + 8,
                        bounds.maxOf { it.bottom } + 8,
                    )
                assertTrue(abs(size.width - panel.right - panel.left) <= 1)
                assertTrue(abs(size.height - panel.bottom - panel.top) <= 1)
                for (scale in 1..2) {
                    val image = rasterizeHeadless(frame.drawCommands, size, scale)
                    checkSurface(image, panel, scale)
                }
            }
        }
    }

    @Test
    fun summaryKeepsTheStandardButtonAccessibleByPointerAndKeyboard() {
        val profile = ShowcaseMinecraftAssetFixture(temporary).assets().profile
        var dismissed = 0
        createMinecraftUiHost(storageSummary { dismissed++ }, profile, fontBackend = LwjglMinecraftFontBackendFactory).use { host ->
            host.attach()
            val size = IntSize(240, 160)
            val frame = host.frame(size)
            val button = frame.semantics.single { it.semantics.role == SemanticsRole.Button }
            assertEquals(UiText.Literal("Done"), button.semantics.label)
            assertTrue(frame.semantics.any { it.semantics.label == UiText.Literal("12 of 27 slots used") })
            val bounds = button.bounds
            host.dispatchPointer(PointerEvent.Press(IntOffset.Zero, PointerButton.Primary))
            host.dispatchPointer(PointerEvent.Release(IntOffset.Zero, PointerButton.Primary))
            assertEquals(0, dismissed)
            for (key in listOf(KeyCode.Tab, KeyCode.Enter)) {
                host.dispatchKeyboard(KeyboardEvent.Press(key, 0))
                host.dispatchKeyboard(KeyboardEvent.Release(key, 0))
                host.frame(size)
            }
            assertEquals(1, dismissed)
            val point = IntOffset(bounds.left + bounds.width / 2, bounds.top + bounds.height / 2)
            host.dispatchPointer(PointerEvent.Press(point, PointerButton.Primary))
            host.dispatchPointer(PointerEvent.Release(point, PointerButton.Primary))
            host.frame(size)
            assertEquals(2, dismissed)
        }
    }

    private fun checkSurface(
        image: HeadlessImage,
        panel: IntRect,
        scale: Int,
    ) {
        fun pixel(
            x: Int,
            y: Int,
        ): Int = image.argbAt((panel.left + x) * scale, (panel.top + y) * scale)

        val face = 0xFFC6C6C6.toInt()
        assertEquals(0, pixel(0, 0))
        assertEquals(0, pixel(panel.width - 1, panel.height - 1))
        assertEquals(0xFF000000.toInt(), pixel(4, 0))
        assertEquals(0xFFFFFFFF.toInt(), pixel(4, 2))
        assertEquals(face, pixel(4, 4))
        assertEquals(face, pixel(panel.width - 3, 2))
        assertEquals(face, pixel(2, panel.height - 3))
        assertEquals(0xFF555555.toInt(), pixel(4, panel.height - 2))
        assertTrue(
            image.copyArgb().withIndex().all { (index, color) ->
                color == 0 || IntOffset(index % image.size.width / scale, index / image.size.width / scale) in panel
            },
        )
    }
}

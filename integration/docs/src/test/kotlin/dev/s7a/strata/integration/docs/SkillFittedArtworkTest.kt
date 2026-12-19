package dev.s7a.strata.integration.docs

import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.integration.docs.skill.destinationPreview
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxWidth
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.runtime.headless.HeadlessImage
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.runtime.minecraft.createMinecraftUiHost
import dev.s7a.strata.runtime.minecraft.font.lwjgl.LwjglMinecraftFontBackendFactory
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.math.abs

/**
 * Checks the sampled artwork and the independent caption through the Minecraft host.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class SkillFittedArtworkTest {
    @TempDir
    lateinit var temporary: Path

    private val light = 0xFFF5EFCE.toInt()
    private val sky = 0xFF172539.toInt()

    @Test
    fun changingAspectRatioPreservesTheLandmarkAndTheTextSize() {
        val profile = ShowcaseMinecraftAssetFixture(temporary).assets().profile
        val natural = IntSize(144, 32)
        val art =
            createDrawImage(natural) { x, y ->
                val dx = x - 108
                val dy = y - 10
                if (dx * dx + dy * dy <= 29) light else sky
            }
        val name = UiText.Literal("Cove")
        val preview =
            UiDefinition("Preview") {
                destinationPreview(ImageSource.Pixels(art), natural, name, Modifier.fillMaxWidth())
            }
        createMinecraftUiHost(preview, profile, fontBackend = LwjglMinecraftFontBackendFactory).use { host ->
            host.attach()
            val captions =
                listOf(108, 144, 215, 216, 288, 317).map { width ->
                    val size = IntSize(width, 80)
                    val frame = host.frame(size)
                    val label = frame.semantics.single { it.semantics.label == name }.bounds
                    assertEquals(52, label.top)
                    assertTrue(abs(label.left + label.right - width) <= 1)
                    for (scale in 1..2) {
                        checkScene(rasterizeHeadless(frame.drawCommands, size, scale), scale)
                    }
                    IntSize(label.width, label.height)
                }
            assertEquals(1, captions.distinct().size)
        }
    }

    private fun checkScene(
        image: HeadlessImage,
        scale: Int,
    ) {
        val scene = bounds(image) { it == light || it == sky }
        val moon = bounds(image) { it == light }
        assertTrue(abs(moon.width - moon.height) <= 1, "Moon stretched to $moon")
        assertTrue(7 * scale <= moon.width, "Moon shrank to $moon")
        assertTrue(abs(image.size.width - scene.left - scene.right) <= 1)
        assertTrue(abs(48 * scale - scene.top - scene.bottom) <= 1)
        assertTrue(abs(scene.width - minOf(image.size.width, 216 * scale)) <= 1)
    }

    private fun bounds(
        image: HeadlessImage,
        matches: (Int) -> Boolean,
    ): IntRect {
        val points =
            image.copyArgb().withIndex().mapNotNull { (index, color) ->
                if (matches(color)) IntOffset(index % image.size.width, index / image.size.width) else null
            }
        return IntRect(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x } + 1, points.maxOf { it.y } + 1)
    }
}

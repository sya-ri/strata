@file:Suppress("DEPRECATION") // Compatibility overloads and regression coverage retain the deprecated screen entry points.

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.PlayerHead
import dev.s7a.strata.component.PlayerHeadScale
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.runtime.UiTree
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.runtime.headless.rasterizeHeadlessRegion
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies the reusable player-head component against Minecraft 26.2 face-layer geometry.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class MinecraftPlayerHeadTest {
    @Test
    fun faceAndHatUseNativeSourcesAndOrder() {
        val skin = testSkin()
        scaledHost(skin, showHat = true, scale = PlayerHeadScale(3)).use { host ->
            host.attach()
            val commands = host.frame(IntSize(24, 24)).drawCommands.map { command -> command as DrawCommand.SampledImage }
            assertEquals(2, commands.size)
            commands.forEach { command -> assertSame(skin, command.image) }
            assertEquals(listOf(FloatRect(8f, 8f, 16f, 16f), FloatRect(40f, 8f, 48f, 16f)), commands.map { command -> command.source })
            assertEquals(List(2) { FloatRect(0f, 0f, 24f, 24f) }, commands.map { command -> command.destination })
            assertEquals(List(2) { 0f }, commands.map { command -> command.alphaCutoff })

            val rendered = rasterizeHeadless(commands, IntSize(24, 24))
            assertEquals(0xFF7F0080.toInt(), rendered.argbAt(0, 0))
            assertEquals(0xFF7F0080.toInt(), rendered.argbAt(23, 23))
        }
    }

    @Test
    fun hatCanBeOmittedWithoutChangingFaceMapping() {
        val skin = testSkin()
        legacyHost(skin, showHat = false, size = 12).use { host ->
            host.attach()
            val command = host.frame(IntSize(12, 12)).drawCommands.single() as DrawCommand.SampledImage
            assertNotSame(skin, command.image)
            assertEquals(IntSize(12, 12), command.image.size)
            assertEquals(FloatRect(0f, 0f, 12f, 12f), command.source)
            assertEquals(FloatRect(0f, 0f, 12f, 12f), command.destination)
            assertEquals(0f, command.alphaCutoff)
            assertEquals(0xFFFF0000.toInt(), rasterizeHeadless(listOf(command), IntSize(12, 12)).argbAt(6, 6))
        }
    }

    @Test
    fun arbitraryLegacySizeUsesRegionClampedPremultipliedBilinearSampling() {
        val skin = splitFaceSkin()
        legacyHost(skin, showHat = false, size = 10).use { host ->
            host.attach()
            val command = host.frame(IntSize(10, 10)).drawCommands.single() as DrawCommand.SampledImage
            val reused = host.frame(IntSize(10, 10)).drawCommands.single() as DrawCommand.SampledImage
            assertSame(command.image, reused.image)
            val rendered = rasterizeHeadless(listOf(command), IntSize(10, 10))
            assertEquals(0xFFFF0000.toInt(), rendered.argbAt(0, 0))
            assertEquals(0xFFE6001A.toInt(), rendered.argbAt(4, 0))
            assertEquals(0xFF1A00E6.toInt(), rendered.argbAt(5, 0))
            assertEquals(0xFF0000FF.toInt(), rendered.argbAt(9, 0))
        }
    }

    @Test
    fun filteredAlphaInterpolatesPremultipliedChannelsWithoutTransparentColorBleed() {
        val skin = transparentSplitFaceSkin()
        legacyHost(skin, showHat = false, size = 10).use { host ->
            host.attach()
            val command = host.frame(IntSize(10, 10)).drawCommands.single() as DrawCommand.SampledImage
            assertEquals(0x00000000, command.image.argbAt(0, 0))
            assertEquals(0x1AFF0000, command.image.argbAt(4, 0))
            assertEquals(0xE6FF0000.toInt(), command.image.argbAt(5, 0))
            assertEquals(0xFFFF0000.toInt(), command.image.argbAt(9, 0))
        }
    }

    @Test
    fun filteredCacheIsReplacedForEqualPixelsWithANewSkinIdentityOrSize() {
        val firstSkin = testSkin()
        val equalSkin = testSkin()
        assertEquals(firstSkin, equalSkin)
        assertNotSame(firstSkin, equalSkin)
        UiTree().use { tree ->
            tree.update(createMinecraftPlayerHeadElement(firstSkin, 10, false, Modifier, null))
            tree.measure(Constraints.fixed(10, 10))
            tree.layout()
            val first = tree.paint().single() as DrawCommand.SampledImage

            tree.update(createMinecraftPlayerHeadElement(equalSkin, 10, false, Modifier, null))
            val replacedSkin = tree.paint().single() as DrawCommand.SampledImage
            assertNotSame(first.image, replacedSkin.image)

            tree.update(createMinecraftPlayerHeadElement(equalSkin, 11, false, Modifier, null))
            tree.measure(Constraints.fixed(11, 11))
            tree.layout()
            val replacedSize = tree.paint().single() as DrawCommand.SampledImage
            assertNotSame(replacedSkin.image, replacedSize.image)
            assertEquals(IntSize(11, 11), replacedSize.image.size)
        }
    }

    @Test
    fun extremeAspectRatiosKeepTheCenteredRegionRepresentableAndRecover() {
        for (extent in listOf(1, 8)) {
            val wide = IntSize(2_000_000_000, extent)
            val tall = IntSize(extent, 2_000_000_000)
            legacyHost(testSkin(), showHat = true, size = 8).use { host ->
                host.attach()
                for (size in listOf(wide, tall)) {
                    val frame = host.frame(size)
                    val left = (size.width - extent) / 2
                    val top = (size.height - extent) / 2
                    val center = IntRect(left, top, left + extent, top + extent)
                    val image = rasterizeHeadlessRegion(frame.drawCommands, center, 1)
                    assertEquals(0xFF7F0080.toInt(), image.argbAt(0, 0))
                    assertEquals(0xFF7F0080.toInt(), image.argbAt(extent - 1, extent - 1))
                }
                assertEquals(2, host.frame(IntSize(8, 8)).drawCommands.size)
            }
        }
    }

    @Test
    fun invalidPixelsUseTheFallbackAndTheAllocationBoundsTheFilteredSize() {
        val wrongSkin = createDrawImage(IntSize(63, 64), IntArray(63 * 64))
        scaledHost(wrongSkin, showHat = true, scale = PlayerHeadScale(3)).use { wrongSource ->
            wrongSource.attach()
            assertTrue(wrongSource.frame(IntSize(24, 24)).drawCommands.isEmpty())
        }
        legacyHost(testSkin(), showHat = true, size = 0).use { wrongSize ->
            wrongSize.attach()
            val rejected = wrongSize.frame(IntSize(24, 24))
            assertTrue(rejected.drawCommands.isEmpty())
            assertTrue(rejected.semantics.isEmpty())
        }
        val skin = testSkin()
        legacyHost(skin, showHat = true, size = 1025).use { oversizedFiltered ->
            oversizedFiltered.attach()
            val frame = oversizedFiltered.frame(IntSize(1025, 1025))
            val layers = frame.drawCommands.filterIsInstance<DrawCommand.SampledImage>()
            assertEquals(2, layers.size)
            assertTrue(layers.all { it.image === skin })
        }

        scaledHost(testSkin(), showHat = true, scale = PlayerHeadScale(3)).use { host ->
            host.attach()
            val face = host.frame(IntSize(23, 27)).drawCommands.first() as DrawCommand.SampledImage
            assertEquals(IntSize(23, 23), face.image.size)
            assertEquals(FloatRect(0f, 2f, 23f, 25f), face.destination)
        }
    }

    @Suppress("DEPRECATION")
    private fun legacyHost(
        skin: DrawImage,
        showHat: Boolean,
        size: Int,
    ): MinecraftUiHost =
        createMinecraftUiHost(
            ScreenDefinition("Player head") { PlayerHead(PlayerSkinSource.Pixels(skin), size, showHat) },
            MinecraftProfileFixture.create(),
        )

    private fun scaledHost(
        skin: DrawImage,
        showHat: Boolean,
        scale: PlayerHeadScale,
    ): MinecraftUiHost =
        createMinecraftUiHost(
            ScreenDefinition("Player head") { PlayerHead(PlayerSkinSource.Pixels(skin), scale, showHat) },
            MinecraftProfileFixture.create(),
        )

    private fun testSkin(): DrawImage {
        val pixels = IntArray(64 * 64)
        fill(pixels, IntRect(8, 8, 16, 16), 0xFFFF0000.toInt())
        fill(pixels, IntRect(40, 8, 48, 16), 0x800000FF.toInt())
        return createDrawImage(IntSize(64, 64), pixels)
    }

    private fun splitFaceSkin(): DrawImage {
        val pixels = IntArray(64 * 64) { 0xFF00FF00.toInt() }
        fill(pixels, IntRect(8, 8, 12, 16), 0xFFFF0000.toInt())
        fill(pixels, IntRect(12, 8, 16, 16), 0xFF0000FF.toInt())
        return createDrawImage(IntSize(64, 64), pixels)
    }

    private fun transparentSplitFaceSkin(): DrawImage {
        val pixels = IntArray(64 * 64) { 0xFF0000FF.toInt() }
        fill(pixels, IntRect(8, 8, 12, 16), 0x0000FF00)
        fill(pixels, IntRect(12, 8, 16, 16), 0xFFFF0000.toInt())
        return createDrawImage(IntSize(64, 64), pixels)
    }

    private fun fill(
        pixels: IntArray,
        rectangle: IntRect,
        color: Int,
    ) {
        for (y in rectangle.top until rectangle.bottom) {
            for (x in rectangle.left until rectangle.right) {
                pixels[y * 64 + x] = color
            }
        }
    }
}

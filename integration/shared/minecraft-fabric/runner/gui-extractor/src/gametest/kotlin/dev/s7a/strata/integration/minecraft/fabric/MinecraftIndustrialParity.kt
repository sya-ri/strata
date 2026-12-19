package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.NativeImage
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.integration.minecraft.fabric.MinecraftParityPresentation.closeFabricScreen
import dev.s7a.strata.integration.minecraft.fabric.MinecraftParityRendering.renderHeadless
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.headless.HeadlessImage
import dev.s7a.strata.runtime.minecraft.MinecraftUiProfile
import dev.s7a.strata.runtime.minecraft.fabric.FabricMinecraftScreen
import dev.s7a.strata.runtime.minecraft.fabric.createMinecraftScreen
import dev.s7a.strata.runtime.minecraft.fabric.loadMinecraftUiImage
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.inputStream

/**
 * Compares the loaded industrial asset's Fabric presentation with the headless reference.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal object MinecraftIndustrialParity {
    /**
     * Returns the verified reference image, releasing the active Fabric screen even when capture or comparison fails.
     */
    internal fun run(
        context: MinecraftLoadedTestContext,
        profile: MinecraftUiProfile,
        output: Path,
    ): HeadlessImage {
        val result = runCatching { capture(context, profile, output) }
        runCanvasTestCleanup(result.exceptionOrNull(), { closeFabricScreen(context) })
        return result.getOrThrow()
    }

    private fun capture(
        context: MinecraftLoadedTestContext,
        profile: MinecraftUiProfile,
        output: Path,
    ): HeadlessImage {
        resizeMinecraftTestWindow(context, IntSize(industrialViewport.width, industrialViewport.height))
        context.runOnClient { minecraft -> minecraft.resizeGui() }
        val headless =
            context.computeOnClient {
                renderHeadless(
                    profile,
                    createIndustrialScreenDefinition(
                        image = { id ->
                            val pixels = loadMinecraftUiImage(id)
                            require(pixels.size == industrialAssets.getValue(id)) { "Unexpected size for $id." }
                            ImageSource.Pixels(pixels)
                        },
                        fuelBinding = null,
                        chargeBinding = null,
                        playerInventory = { null },
                    ),
                    industrialViewport,
                    industrialPointer,
                )
            }
        val headlessPath = output.resolve("strata-industrial-headless.png")
        Files.write(headlessPath, headless.encodePng())
        context.movePointerRaw(industrialPointer.x.toDouble(), industrialPointer.y.toDouble())
        context.setScreen {
            createMinecraftScreen(
                createIndustrialScreenDefinition(
                    fuelBinding = null,
                    chargeBinding = null,
                    playerInventory = { null },
                    modifier = MinecraftParityRendering.captureBackdrop,
                ),
                profile,
                parent = null,
            )
        }
        context.waitForScreen(FabricMinecraftScreen::class.java)
        context.movePointerRaw(industrialPointer.x.toDouble(), industrialPointer.y.toDouble())
        context.waitTicks(2)
        NativeImage.read(headlessPath.inputStream()).use { expected ->
            context.assertScreenshotEquals(
                expected,
                "strata-industrial-fabric",
                output,
                IntSize(industrialViewport.width, industrialViewport.height),
            )
        }
        return headless
    }

    private val industrialViewport = IntSize(320, 180)
    private val industrialPointer = IntOffset.Zero
    private val industrialAssets =
        mapOf(
            ResourceId("strata_test", "textures/gui/machine_panel.png") to IntSize(9, 9),
            ResourceId("strata_test", "textures/gui/slot_well.png") to IntSize(18, 18),
            ResourceId("strata_test", "textures/gui/coal_generator.png") to IntSize(32, 32),
            ResourceId("strata_test", "textures/gui/power_symbols.png") to IntSize(64, 16),
        )
}

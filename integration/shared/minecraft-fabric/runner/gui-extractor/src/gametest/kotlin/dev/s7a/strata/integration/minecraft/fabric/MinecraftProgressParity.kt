package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.NativeImage
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.integration.minecraft.fabric.MinecraftParityRendering.renderHeadless
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.render.DrawImage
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
 * Verifies the advancement-inspired downstream component through Fabric and headless paths.
 *
 * The caller owns the loaded client, selected profile, and output directory.
 */
internal object MinecraftProgressParity {
    /**
     * Requires exact full-frame equality while using assets loaded from Minecraft's active resource manager.
     *
     * @param context loaded client context.
     * @param profile immutable active-resource UI profile.
     * @param output contained build directory receiving evidence images.
     * @return detached verified headless pixels.
     * @throws AssertionError when Fabric differs from headless output.
     * @throws Throwable when resource, host, rendering, screenshot, or filesystem work fails.
     */
    @OptIn(InternalStrataRuntimeApi::class)
    internal fun run(
        context: MinecraftLoadedTestContext,
        profile: MinecraftUiProfile,
        output: Path,
    ): HeadlessImage {
        val assets = loadAssets(context)
        resizeMinecraftTestWindow(context, IntSize(viewport.width, viewport.height))
        context.runOnClient { minecraft -> minecraft.resizeGui() }
        val headless = renderHeadless(profile, definition(assets), viewport, IntOffset.Zero)
        val headlessPath = output.resolve("strata-progress-headless.png")
        Files.write(headlessPath, headless.encodePng())
        context.movePointerRaw(0.0, 0.0)
        context.setScreen { createMinecraftScreen(definition(assets, MinecraftParityRendering.captureBackdrop), profile, parent = null) }
        context.waitForScreen(FabricMinecraftScreen::class.java)
        context.waitTicks(2)
        NativeImage.read(headlessPath.inputStream()).use { expected ->
            context.assertScreenshotEquals(
                expected,
                "strata-progress-fabric",
                output,
                IntSize(viewport.width, viewport.height),
            )
        }
        closeFabricScreen(context)
        return headless
    }

    private fun loadAssets(context: MinecraftLoadedTestContext): ProgressAssets =
        context.computeOnClient {
            ProgressAssets(
                loadMinecraftUiImage(ResourceId("minecraft", "textures/gui/advancements/window.png")),
                loadMinecraftUiImage(ResourceId("minecraft", "textures/gui/advancements/backgrounds/stone.png")),
                loadMinecraftUiImage(ResourceId("minecraft", "textures/gui/sprites/advancements/task_frame_obtained.png")),
                loadMinecraftUiImage(ResourceId("minecraft", "textures/gui/sprites/advancements/task_frame_unobtained.png")),
                loadMinecraftUiImage(ResourceId("strata_test", "textures/gui/power_symbols.png")),
            ).also { assets ->
                require(assets.symbols.size == IntSize(64, 16)) { "The milestone symbols have the wrong size." }
                require(assets.window.size == IntSize(256, 256)) { "The active advancement window has the wrong size." }
                require(assets.background.size == IntSize(16, 16)) { "The active advancement background has the wrong size." }
                require(assets.obtained.size == IntSize(26, 26) && assets.unobtained.size == IntSize(26, 26)) {
                    "The active advancement task frame has the wrong size."
                }
            }
        }

    private fun definition(
        assets: ProgressAssets,
        modifier: Modifier = Modifier,
    ) = createProgressScreenDefinition(
        ImageSource.Pixels(assets.window),
        ImageSource.Pixels(assets.background),
        ImageSource.Pixels(assets.obtained),
        ImageSource.Pixels(assets.unobtained),
        ImageSource.Pixels(assets.symbols),
        modifier,
    )

    private fun closeFabricScreen(context: MinecraftLoadedTestContext) {
        context.runOnClient { minecraft ->
            val current = MinecraftClientScreenAccess.currentScreen(minecraft)
            if (current is FabricMinecraftScreen) current.onClose()
        }
        context.waitFor { minecraft -> (MinecraftClientScreenAccess.currentScreen(minecraft) is FabricMinecraftScreen).not() }
    }

    private data class ProgressAssets(
        val window: DrawImage,
        val background: DrawImage,
        val obtained: DrawImage,
        val unobtained: DrawImage,
        val symbols: DrawImage,
    )

    private val viewport = IntSize(320, 180)
}

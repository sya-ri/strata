package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.Stack
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.SampledImageOrientation
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.khronos.webgl.Uint8ClampedArray
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies cropped physical storage against pixel-center coverage and the original sampling transform.
 */
internal class WebImageRasterizerTest {
    @Test
    fun translatedTexelTiesSurviveCroppingAtTripleDensity() {
        val image = createDrawImage(IntSize(6, 6), IntArray(36) { 0xff000000.toInt() or ((it % 6) shl 16) or ((it / 6) shl 8) })
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val viewport = IntSize(10, 10)
        val clip = FloatRect(4.5f, 4.5f, 5f, 5f)
        withDensity(3) {
            fun sample(
                start: Float,
                physical: Boolean,
            ): List<Int> {
                val target = FloatRect(start, start, start + 5f, start + 5f)
                WebImageRasterizer.draw(canvas, image, FloatRect(0f, 0f, 6f, 6f), target, viewport, clip, ArgbColor(-1), 0f, SampledImageOrientation.Normal, physicalSampling = physical)
                assertEquals(2, canvas.width)
                assertEquals(2, canvas.height)
                val context = canvas.getContext("2d") as CanvasRenderingContext2D
                val pixel = context.getImageData(1.0, 1.0, 1.0, 1.0).data
                return (0..3).map { pixel.unsigned(it) }
            }
            // The final visible center is 14.5 on both axes, exactly one texel from the original edge at 12.
            assertEquals(listOf(1, 1, 0, 255), sample(4f, physical = true))
            assertEquals(listOf(0, 0, 0, 255), sample(4.001f, physical = true))
            assertEquals(listOf(0, 0, 0, 255), sample(4f, physical = false))
        }
    }

    @Test
    fun exactTexelBoundariesSurviveDownsamplingInBothDirections() {
        val size = IntSize(26, 38)
        val image =
            createDrawImage(
                size,
                IntArray(size.width * size.height) { index ->
                    0xff000000.toInt() or ((index % size.width) shl 16) or ((index / size.width) shl 8)
                },
            )
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val source = FloatRect(0f, 0f, 26f, 38f)
        val target = FloatRect(0f, 0f, 13f, 19f)
        val viewport = IntSize(13, 19)
        withDensity(1) {
            for (orientation in SampledImageOrientation.entries) {
                for (physical in listOf(true, false)) {
                    WebImageRasterizer.draw(canvas, image, source, target, viewport, null, ArgbColor(-1), 0f, orientation, physical)
                    val context = canvas.getContext("2d") as CanvasRenderingContext2D
                    val pixels = context.getImageData(0.0, 0.0, 13.0, 19.0).data
                    for (y in 0 until viewport.height) {
                        for (x in 0 until viewport.width) {
                            val sx = if (orientation.flipX) size.width - (2 * x + 1) else 2 * x + 1
                            val sy = if (orientation.flipY) size.height - (2 * y + 1) else 2 * y + 1
                            val offset = (y * viewport.width + x) * 4
                            assertEquals(sx, pixels.unsigned(offset), "$orientation physical=$physical x=$x")
                            assertEquals(sy, pixels.unsigned(offset + 1), "$orientation physical=$physical y=$y")
                        }
                    }
                }
            }
        }
    }

    @Test
    fun legacyPhysicalBlitsUseTheSameVisibleRegionAndSourceMapping() {
        val image = createDrawImage(IntSize(2, 2), intArrayOf(0xffff0000.toInt(), 0xff00ff00.toInt(), 0xff0000ff.toInt(), 0xffffff00.toInt()))
        val command = DrawCommand.BlitImagePixels(image, IntRect(0, 0, 2, 2), IntRect(-10000, -10000, 10000, 10000))
        for (density in 1..3) {
            withDensity(density) {
                val canvas = document.createElement("canvas") as HTMLCanvasElement
                WebImageRasterizer.draw(canvas, command, IntSize(6, 6), FloatRect(1f, 1f, 3f, 3f))
                assertEquals(2 * density, canvas.width)
                assertEquals(2 * density, canvas.height)
                val context = canvas.getContext("2d") as CanvasRenderingContext2D
                val pixels = context.getImageData(0.0, 0.0, canvas.width.toDouble(), canvas.height.toDouble()).data
                for (index in 0 until canvas.width * canvas.height) {
                    assertEquals(listOf(255, 255, 0, 255), (0..3).map { pixels.unsigned(index * 4 + it) })
                }
                canvas.width = 0
                canvas.height = 0
            }
        }
    }

    @Test
    fun fractionalClipsPreserveSamplingOrientationAndTintAtEachDensity() {
        val image = createDrawImage(IntSize(4, 4), IntArray(16) { 0xff00000d.toInt() or ((it % 4 * 50) shl 16) or ((it / 4 * 60) shl 8) })
        val source = FloatRect(0.25f, 0.5f, 3.75f, 3.5f)
        val destination = FloatRect(-0.25f, 0.25f, 3.75f, 4.25f)
        val clip = FloatRect(0.6f, 0.7f, 2.7f, 3.3f)
        for (density in 1..3) {
            withDensity(density) {
                val xs = (0 until 3 * density).filter { clip.left <= (it + 0.5) / density && (it + 0.5) / density < clip.right }
                val ys = (0 until 4 * density).filter { clip.top <= (it + 0.5) / density && (it + 0.5) / density < clip.bottom }
                for (orientation in SampledImageOrientation.entries) {
                    for (physical in listOf(false, true)) {
                        val canvas = document.createElement("canvas") as HTMLCanvasElement
                        WebImageRasterizer.draw(canvas, image, source, destination, IntSize(3, 4), clip, ArgbColor(0xff8040ff.toInt()), 0f, orientation, physical)
                        assertEquals(xs.size, canvas.width)
                        assertEquals(ys.size, canvas.height)
                        assertEquals(
                            xs.first().toDouble() / density,
                            canvas.style.left
                                .removeSuffix("px")
                                .toDouble(),
                            0.00001,
                        )
                        assertEquals(
                            ys.first().toDouble() / density,
                            canvas.style.top
                                .removeSuffix("px")
                                .toDouble(),
                            0.00001,
                        )
                        val context = canvas.getContext("2d") as CanvasRenderingContext2D
                        val pixels = context.getImageData(0.0, 0.0, xs.size.toDouble(), ys.size.toDouble()).data
                        ys.forEachIndexed { row, y ->
                            xs.forEachIndexed { column, x ->
                                val px = (x + 0.5) / density
                                val py = (y + 0.5) / density
                                val sampleX = if (physical) px else floor(px) + 0.5
                                val sampleY = if (physical) py else floor(py) + 0.5
                                val fx = (sampleX - destination.left) / destination.width
                                val fy = (sampleY - destination.top) / destination.height
                                val sx = floor(if (orientation.flipX) source.right - fx * source.width else source.left + fx * source.width).toInt().coerceIn(0, 3)
                                val sy = floor(if (orientation.flipY) source.bottom - fy * source.height else source.top + fy * source.height).toInt().coerceIn(0, 3)
                                val expected = listOf((sx * 50 * 128 / 255.0).roundToInt(), (sy * 60 * 64 / 255.0).roundToInt(), 13, 255)
                                val index = (row * xs.size + column) * 4
                                assertEquals(expected, (0..3).map { pixels.unsigned(index + it) }, "$density $orientation $physical at $x,$y")
                            }
                        }
                        canvas.width = 0
                        canvas.height = 0
                    }
                }
            }
        }
    }

    @Test
    fun invisibleImagesReleaseStorageWithoutRequestingAContext() {
        val image = createDrawImage(IntSize(1, 1), intArrayOf(-1))
        val source = FloatRect(0f, 0f, 1f, 1f)
        val visible = FloatRect(-10000f, -10000f, 10000f, 10000f)
        val cases =
            listOf(
                FloatRect(10000f, 10000f, 20000f, 20000f) to null,
                visible to FloatRect(0f, 0f, 0f, 8f),
                FloatRect(1f, 1f, 2f, 2f) to FloatRect(3f, 3f, 4f, 4f),
                FloatRect(0.01f, 0.01f, 0.02f, 0.02f) to null,
            )
        for (density in 1..3) {
            withDensity(density) {
                cases.forEach { (destination, clip) ->
                    val canvas = document.createElement("canvas") as HTMLCanvasElement
                    canvas.width = 4
                    canvas.height = 4
                    rejectPixelStorage(canvas) { error("Invisible image requested pixel storage") }
                    WebImageRasterizer.draw(canvas, image, source, destination, IntSize(8, 8), clip, ArgbColor(-1), 0f, SampledImageOrientation.Normal)
                    assertEquals(0, canvas.width)
                    assertEquals(0, canvas.height)
                    assertEquals("0px", canvas.style.width)
                    assertEquals("0px", canvas.style.height)
                    assertEquals("0px", canvas.style.left)
                    assertEquals("0px", canvas.style.top)
                }
            }
        }
    }

    @Test
    fun stackedImagesShareOneBackingPixelBudget() {
        val root = document.createElement("div") as HTMLElement
        val image = ImageSource.Pixels(createDrawImage(IntSize(1, 1), intArrayOf(-1)))
        val size = IntSize(1_500, 1_500)
        withDensity(2) {
            val host =
                mountWeb(
                    UiDefinition {
                        Stack {
                            Image(image, size)
                            Image(image, size)
                        }
                    },
                    root,
                    size,
                )
            try {
                val first = root.querySelector("canvas") as HTMLCanvasElement
                val last = root.querySelector("canvas + canvas") as HTMLCanvasElement
                assertEquals(1_500, first.width)
                assertEquals(3_000, last.width)
                assertTrue(first.width * first.height + last.width * last.height <= WebImageRasterizer.FRAME_PIXELS)
            } finally {
                host.close()
            }
        }
    }

    @Test
    fun excessiveDensityReducesOnlyBackingStorageAndClipsRestoreFullResolution() {
        val image = createDrawImage(IntSize(2, 1), intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt()))
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val viewport = IntSize(2_200, 2_000)
        val command = DrawCommand.BlitImage(image, IntRect(0, 0, 2, 1), IntRect(0, 0, 2_200, 2_000))
        withDensity(2) {
            WebImageRasterizer.draw(canvas, command, viewport, null)
            assertEquals("2200px", canvas.style.width)
            assertEquals("2000px", canvas.style.height)
            assertEquals(2_200, canvas.width)
            assertEquals(2_000, canvas.height)
            val context = canvas.getContext("2d") as CanvasRenderingContext2D
            assertEquals(255, context.getImageData(0.0, 0.0, 1.0, 1.0).data.unsigned(0))
            assertEquals(255, context.getImageData(2199.0, 1999.0, 1.0, 1.0).data.unsigned(2))
            WebImageRasterizer.draw(canvas, command, viewport, FloatRect(1200f, 0f, 1300f, 100f))
            assertEquals(200, canvas.width)
            assertEquals(200, canvas.height)
            assertEquals("1200px", canvas.style.left)
            assertEquals(255, context.getImageData(0.0, 0.0, 1.0, 1.0).data.unsigned(2))
            WebImageRasterizer.draw(canvas, command, viewport, null, maxPixels = 0)
            assertEquals(0, canvas.width)
            assertEquals(0, canvas.height)
        }
    }

    @Test
    fun repaintingTheSameSizeClearsDiscardedPixelsWithoutResettingTheCanvas() {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val bounds = FloatRect(0f, 0f, 2f, 1f)
        val size = IntSize(2, 1)
        val image = createDrawImage(size, intArrayOf(0x40ff0000, 0xff00ff00.toInt()))
        withDensity(1) {
            fun paint(cutoff: Float) {
                WebImageRasterizer.draw(canvas, image, bounds, bounds, size, null, ArgbColor(-1), cutoff, SampledImageOrientation.Normal)
            }
            paint(0f)
            val context = canvas.getContext("2d") as CanvasRenderingContext2D
            assertEquals(64, context.getImageData(0.0, 0.0, 1.0, 1.0).data.unsigned(3))
            assertEquals(0, canvas.countAttributeChanges { paint(0.5f) })
            val data = context.getImageData(0.0, 0.0, 2.0, 1.0).data
            assertEquals(listOf(0, 0, 0, 0, 0, 255, 0, 255), (0..7).map { data.unsigned(it) })
        }
    }

    @Test
    fun untintedSamplesPreserveStraightRgbaBeforeCanvasPremultiplication() {
        assertEquals(
            listOf(155, 222, 243, 0, 155, 222, 243, 127, 155, 222, 243, 128, 155, 222, 243, 255),
            submittedChannels(ArgbColor(-1), 0f),
        )
    }

    @Test
    fun cutoffIncludesTheExactFloatAlphaBeforeAndAfterTinting() {
        // Keep the same single-precision boundaries on JS, Wasm and the headless renderer.
        val alpha = Float.fromBits((128f / 255f).toBits())
        val multiplied = Float.fromBits((alpha * alpha).toBits())
        val tint = ArgbColor(0x80ffffff.toInt())
        assertEquals(128, submittedChannels(ArgbColor(-1), alpha)[11])
        assertEquals(0, submittedChannels(ArgbColor(-1), Float.fromBits(alpha.toBits() + 1))[11])
        assertEquals(64, submittedChannels(tint, multiplied)[11])
        assertEquals(0, submittedChannels(tint, Float.fromBits(multiplied.toBits() + 1))[11])
    }

    @Test
    fun cutoffUsesUnroundedAlphaEvenWhenAdjacentSamplesQuantizeToTheSameByte() {
        val tint = ArgbColor(0x80807f33.toInt())
        assertEquals(
            listOf(78, 111, 49, 0, 78, 111, 49, 64, 78, 111, 49, 64, 78, 111, 49, 128),
            submittedChannels(tint, 0f),
        )
        // 127 * 128 / 255² is just below one quarter, while 128 * 128 / 255² is above it.
        assertEquals(
            listOf(0, 0, 0, 0, 0, 0, 0, 0, 78, 111, 49, 64, 78, 111, 49, 128),
            submittedChannels(tint, 0.25f),
        )
    }

    private fun submittedChannels(
        tint: ArgbColor,
        cutoff: Float,
    ): List<Int> {
        val size = IntSize(2, 2)
        val image = createDrawImage(size, intArrayOf(0x009bdef3, 0x7f9bdef3, 0x809bdef3.toInt(), 0xff9bdef3.toInt()))
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val bounds = FloatRect(0f, 0f, 2f, 2f)
        var channels = emptyList<Int>()
        captureChannels(canvas.getContext("2d") as CanvasRenderingContext2D) { data ->
            channels = List(data.length) { data.unsigned(it) }
        }
        withDensity(1) {
            WebImageRasterizer.draw(canvas, image, bounds, bounds, size, null, tint, cutoff, SampledImageOrientation.Normal)
        }
        return channels
    }

    @Test
    fun alphaCutoffStillDiscardsSamplesAfterCropping() {
        val image = createDrawImage(IntSize(1, 1), intArrayOf(0x40ffffff))
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        withDensity(2) {
            WebImageRasterizer.draw(canvas, image, FloatRect(0f, 0f, 1f, 1f), FloatRect(-10000f, -10000f, 10000f, 10000f), IntSize(1, 1), null, ArgbColor(-1), 0.5f, SampledImageOrientation.Normal)
            val context = canvas.getContext("2d") as CanvasRenderingContext2D
            val pixels = context.getImageData(0.0, 0.0, 2.0, 2.0).data
            assertEquals(List(16) { 0 }, (0 until 16).map { pixels.unsigned(it) })
        }
    }
}

private fun captureChannels(
    context: CanvasRenderingContext2D,
    receive: (Uint8ClampedArray) -> Unit,
): Unit = js("context.putImageData = function(pixels) { receive(pixels.data) }")

private fun rejectPixelStorage(
    canvas: HTMLCanvasElement,
    fail: () -> Unit,
): Unit = js("canvas.getContext = fail")

package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageScale
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.PlayerHead
import dev.s7a.strata.component.PlayerHeadScale
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.imageBackground
import dev.s7a.strata.modifier.scaleToFit
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.SampledImageOrientation
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import kotlinx.browser.window
import org.khronos.webgl.get
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame

/**
 * Verifies actual canvas pixels for prepared resources and normalized face/hat layers.
 */
internal class WebImageTest {
    @Test
    fun outputDensityPreservesTheDifferenceBetweenLogicalAndPhysicalSampling() {
        val objects = js("Object")
        val original = objects.getOwnPropertyDescriptor(window, "devicePixelRatio")
        objects.defineProperty(window, "devicePixelRatio", js("({ configurable: true, value: 2 })"))
        try {
            val image = createDrawImage(IntSize(2, 1), intArrayOf(0xffff0000.toInt(), 0xff00ff00.toInt()))
            val canvas = document.createElement("canvas") as HTMLCanvasElement
            val source = FloatRect(0f, 0f, 2f, 1f)
            val destination = FloatRect(0f, 0f, 1f, 1f)
            val viewport = IntSize(1, 1)
            WebImageRasterizer.draw(canvas, image, source, destination, viewport, null, ArgbColor(-1), 0f, SampledImageOrientation.Normal, physicalSampling = false)
            val context = canvas.getContext("2d") as CanvasRenderingContext2D
            val logical = context.getImageData(0.0, 0.0, 2.0, 1.0).data
            assertEquals(listOf(0, 255, 0, 255, 0, 255, 0, 255), (0 until 8).map { logical[it].toInt() })
            WebImageRasterizer.draw(canvas, image, source, destination, viewport, null, ArgbColor(-1), 0f, SampledImageOrientation.Normal)
            val physical = context.getImageData(0.0, 0.0, 2.0, 1.0).data
            assertEquals(listOf(255, 0, 0, 255, 0, 255, 0, 255), (0 until 8).map { physical[it].toInt() })
        } finally {
            if (original == null) js("Reflect").deleteProperty(window, "devicePixelRatio") else objects.defineProperty(window, "devicePixelRatio", original)
        }
    }

    @Test
    fun presentationFailureReleasesNewNodesAllocatedBeforeTheFailure() {
        val image = createDrawImage(IntSize(1, 1), intArrayOf(-1))
        val root = document.createElement("div") as HTMLElement
        val failure = IllegalStateException("DOM insertion failed")
        val insert = root.asDynamic().insertBefore
        var allocated: HTMLCanvasElement? = null
        root.asDynamic().insertBefore = { element: HTMLElement, cursor: HTMLElement? ->
            if (element is HTMLCanvasElement) {
                allocated = element
                throw failure
            }
            insert.call(root, element, cursor)
        }
        val thrown =
            assertFailsWith<IllegalStateException> {
                mountWeb(
                    UiDefinition {
                        Stack {
                            Text("Allocated before failure")
                            Image(ImageSource.Pixels(image), IntSize(10, 10))
                        }
                    },
                    root,
                    IntSize(10, 10),
                )
            }
        assertSame(failure, thrown)
        assertEquals(0, allocated?.width)
        assertEquals(0, allocated?.height)
        assertFalse(root.hasChildNodes())
    }

    @Test
    fun arbitraryHeadSamplingInterpolatesInsideTheFaceWithoutAtlasBleed() {
        val image =
            createDrawImage(
                IntSize(64, 64),
                IntArray(4096) { index ->
                    val x = index % 64
                    val y = index / 64
                    if (x in 8..15 && y in 8..15) 0xff000000.toInt() or (((x - 8) * 255 / 7) shl 16) else 0xff0000ff.toInt()
                },
            )
        val face = sampleWebHeadRegion(image, IntRect(8, 8, 16, 16), 13)
        assertEquals(0xff000000.toInt(), face.argbAt(0, 0))
        assertEquals(127, face.argbAt(6, 6) ushr 16 and 255)
        assertEquals(0xffff0000.toInt(), face.argbAt(12, 12))
    }

    @Test
    fun absentRegionsAndUnpreparedResourcesAreTransparentUntilUsable() {
        val missing = ImageSource.Resource(ResourceId("test", "not_registered"))
        val source = ImageSource.Pixels(createDrawImage(IntSize(1, 1), intArrayOf(-1)))
        val region = mutableStateOf(IntRect(1, 0, 2, 1))
        val viewport = IntSize(4, 4)
        val root = document.createElement("div") as HTMLElement
        val host =
            mountWeb(
                UiDefinition {
                    Stack(modifier = Modifier.imageBackground(source, Insets.all(1))) {
                        Image(missing, viewport, Modifier.imageBackground(missing))
                        Image(source, region.value, viewport)
                    }
                },
                root,
                viewport,
            )
        try {
            assertEquals(1, root.querySelectorAll("canvas").length)
            assertEquals("4px", (root.querySelector("canvas") as HTMLCanvasElement).style.width)
            region.value = IntRect(0, 0, 1, 1)
            host.render(viewport)
            assertEquals(2, root.querySelectorAll("canvas").length)
            region.value = IntRect(0, 0, 0, 0)
            host.render(viewport)
            assertEquals(1, root.querySelectorAll("canvas").length)
        } finally {
            host.close()
        }
    }

    @Test
    fun tinyTilesInsideAnExtremeLogicalSurfaceUseOneBoundedCanvas() {
        val image = ImageSource.Pixels(createDrawImage(IntSize(2, 2), IntArray(4) { -1 }))
        val root = document.createElement("div") as HTMLElement
        val size = IntSize(16, 16)
        val host =
            mountWeb(
                UiDefinition {
                    Stack(modifier = Modifier.scaleToFit(IntSize(100_000, 100_000)).imageBackground(image, ImageScale.Tile)) {}
                },
                root,
                size,
            )
        try {
            assertEquals(1, root.querySelectorAll("canvas").length)
            assertEquals("16px", (root.querySelector("canvas") as HTMLCanvasElement).style.width)
        } finally {
            host.close()
        }
    }

    @Test
    fun preparedResourceUsesSourcePixelsAndReleasesOwnedCanvases() {
        val id = ResourceId("test", "image.png")
        val image = createDrawImage(IntSize(2, 1), intArrayOf(0xffff0000.toInt(), 0xff00ff00.toInt()))
        val root = document.createElement("div") as HTMLElement
        val host = mountWeb(UiDefinition { Stack { Image(ImageSource.Resource(id), IntSize(4, 2)) } }, root, IntSize(10, 10), WebUiResources(mapOf(id to image)))
        val canvas = root.querySelector("canvas") as HTMLCanvasElement
        val context = canvas.getContext("2d") as CanvasRenderingContext2D
        val pixels = context.getImageData(0.0, 0.0, canvas.width.toDouble(), canvas.height.toDouble()).data
        assertEquals(255, pixels[0].toInt())
        assertEquals(0, pixels[1].toInt())
        val last = (canvas.width - 1) * 4
        assertEquals(0, pixels[last].toInt())
        assertEquals(255, pixels[last + 1].toInt())
        host.close()
        assertFalse(root.hasChildNodes())
        assertEquals(0, canvas.width)
        assertEquals(0, canvas.height)
    }

    @Suppress("DEPRECATION")
    @Test
    fun oversizedHeadOnlyFiltersTheAllocatedSquare() {
        val skin = createDrawImage(IntSize(64, 64), IntArray(4096) { -1 })
        val root = document.createElement("div") as HTMLElement
        val host =
            mountWeb(
                UiDefinition { PlayerHead(PlayerSkinSource.Pixels(skin), size = 46341, showHat = false) },
                root,
                IntSize(23, 17),
            )
        val face = root.querySelector("canvas") as HTMLCanvasElement
        assertEquals(face.width, face.height)
        assertEquals("17px", face.style.width)
        host.close()
    }

    @Test
    fun playerHeadPreservesFaceAndHatInSeparatePaintLayers() {
        val skin =
            createDrawImage(
                IntSize(64, 64),
                IntArray(4096) { index ->
                    when (index % 64) {
                        in 8..15 -> 0xffff0000.toInt()
                        in 40..47 -> 0x8000ff00.toInt()
                        else -> 0
                    }
                },
            )
        val root = document.createElement("div") as HTMLElement
        val host = mountWeb(UiDefinition { Stack { PlayerHead(PlayerSkinSource.Pixels(skin), PlayerHeadScale(1)) } }, root, IntSize(16, 16))
        val canvases = root.querySelectorAll("canvas")
        assertEquals(2, canvases.length)
        val face = canvases.item(0) as HTMLCanvasElement
        val hat = canvases.item(1) as HTMLCanvasElement

        fun pixel(canvas: HTMLCanvasElement): List<Int> {
            val context = canvas.getContext("2d") as CanvasRenderingContext2D
            val data = context.getImageData(0.0, 0.0, 1.0, 1.0).data
            return (0 until 4).map { data[it].toInt() }
        }
        assertEquals(listOf(255, 0, 0, 255), pixel(face))
        assertEquals(listOf(0, 255, 0, 128), pixel(hat))
        val composite = document.createElement("canvas") as HTMLCanvasElement
        composite.width = face.width
        composite.height = face.height
        val context = composite.getContext("2d") as CanvasRenderingContext2D
        context.drawImage(face, 0.0, 0.0)
        context.drawImage(hat, 0.0, 0.0)
        assertEquals(listOf(127, 128, 0, 255), pixel(composite))
        host.close()
        assertFalse(root.hasChildNodes())
    }
}

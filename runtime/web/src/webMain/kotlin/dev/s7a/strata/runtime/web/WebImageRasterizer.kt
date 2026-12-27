package dev.s7a.strata.runtime.web

import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.SampledImageOrientation
import dev.s7a.strata.runtime.render.DrawCommand
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Samples immutable pixels at physical pixel centers, retaining no texture or historical image cache.
 * Each owned canvas contains only its current command; replacement and host close remove that canvas.
 */
internal object WebImageRasterizer {
    /**
     * Aggregate physical storage available to image elements in one DOM frame, in pixels.
     */
    const val FRAME_PIXELS: Int = 16_777_216

    private const val MAX_AXIS = 16_384

    /**
     * Decodes each portable image command through the same viewport-bounded sampler.
     */
    fun draw(
        canvas: HTMLCanvasElement,
        command: DrawCommand,
        viewport: IntSize,
        clip: FloatRect?,
        maxPixels: Int = FRAME_PIXELS,
    ) {
        when (command) {
            is DrawCommand.SampledImage -> draw(canvas, command.image, command.source, command.destination, viewport, clip, command.tint, command.alphaCutoff, command.orientation, maxPixels = maxPixels)
            is DrawCommand.BlitImage -> draw(canvas, command.image, floating(command.source), floating(command.destination), viewport, clip, ArgbColor(-1), 0f, SampledImageOrientation.Normal, physicalSampling = false, maxPixels = maxPixels)
            is DrawCommand.BlitImagePixels -> draw(canvas, command.image, floating(command.source), floating(command.destination), viewport, clip, ArgbColor(-1), 0f, SampledImageOrientation.Normal, maxPixels = maxPixels)
            else -> error("Unexpected web image command.")
        }
    }

    private fun floating(bounds: IntRect): FloatRect = FloatRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())

    /**
     * Rasterizes only covered pixel centers inside the viewport and clip, preserving the original source mapping.
     * Empty coverage releases the current bitmap without allocating image data; visible coverage retains the physical pixel budget.
     */
    fun draw(
        canvas: HTMLCanvasElement,
        image: DrawImage,
        source: FloatRect,
        destination: FloatRect,
        viewport: IntSize,
        clip: FloatRect?,
        tint: ArgbColor,
        cutoff: Float,
        orientation: SampledImageOrientation,
        physicalSampling: Boolean = true,
        maxPixels: Int = FRAME_PIXELS,
    ) {
        val scale = window.devicePixelRatio.takeIf { it.isFinite() && it <= MAX_AXIS }?.coerceAtLeast(1.0) ?: 1.0

        val horizontal = SamplingAxis(destination.left, destination.right, clip?.left, clip?.right, viewport.width, scale, physicalSampling)
        val vertical = SamplingAxis(destination.top, destination.bottom, clip?.top, clip?.bottom, viewport.height, scale, physicalSampling)
        val columns = horizontal.length
        val rows = vertical.length
        if (columns <= 0.0 || rows <= 0.0 || maxPixels <= 0) {
            canvas.width = 0
            canvas.height = 0
            canvas.style.left = "0px"
            canvas.style.top = "0px"
            canvas.style.width = "0px"
            canvas.style.height = "0px"
            return
        }
        val bitmap = bitmapSize(columns, rows, maxPixels)
        val width = bitmap.width
        val height = bitmap.height
        // Assigning even the same dimension resets the bitmap. The full ImageData replaces every old pixel.
        if (canvas.width != width) {
            // Avoid combining a wider bitmap with the previous height beyond the frame budget.
            canvas.height = 0
            canvas.width = width
        }
        if (canvas.height != height) canvas.height = height
        canvas.style.left = "${horizontal.origin / scale}px"
        canvas.style.top = "${vertical.origin / scale}px"
        canvas.style.width = "${columns / scale}px"
        canvas.style.height = "${rows / scale}px"
        canvas.style.setProperty("image-rendering", "pixelated")
        val context = canvas.getContext("2d") as? CanvasRenderingContext2D ?: return
        val pixels = context.createImageData(width.toDouble(), height.toDouble())
        val sourceX = horizontal.texels(width, source.left, source.right, orientation.flipX)
        val sourceY = vertical.texels(height, source.top, source.bottom, orientation.flipY)
        rasterize(WebImagePixels(pixels.data), image, sourceX, sourceY, tint, cutoff)
        context.putImageData(pixels, 0.0, 0.0)
    }

    private fun rasterize(
        output: WebImagePixels,
        image: DrawImage,
        sourceX: IntArray,
        sourceY: IntArray,
        tint: ArgbColor,
        cutoff: Float,
    ) {
        val untinted = tint == ArgbColor(-1)
        val minimumAlpha = minimumSourceAlpha(tint.value ushr 24, cutoff)
        for (y in sourceY.indices) {
            val sy = sourceY[y]
            if (sy < 0) continue
            val offset = y * sourceX.size
            for (x in sourceX.indices) {
                val sx = sourceX[x]
                if (sx < 0) continue
                val argb = image.argbAt(sx, sy)
                if (minimumAlpha <= (argb ushr 24)) {
                    output[offset + x] = if (untinted) argb else tinted(argb, tint.value)
                }
            }
        }
    }

    // Use the same Float boundaries as the headless sampler even when JS keeps intermediates in double precision.
    // The product is monotone, so only one search per draw is needed. 256 rejects every source byte.
    private fun minimumSourceAlpha(
        tintAlpha: Int,
        cutoff: Float,
    ): Int {
        if (cutoff <= 0f) return 0

        fun single(value: Float): Float = Float.fromBits(value.toBits())

        val threshold = single(cutoff)
        val tint = single(tintAlpha / 255f)
        var lower = 0
        var upper = 256
        while (lower < upper) {
            val middle = (lower + upper) ushr 1
            val alpha = single(single(middle / 255f) * tint)
            if (alpha < threshold) lower = middle + 1 else upper = middle
        }
        return lower
    }

    private fun tinted(
        argb: Int,
        tint: Int,
    ): Int {
        // Products divided by 255 never land on a half-integer, so this matches Uint8ClampedArray rounding.
        fun channel(shift: Int): Int = ((argb ushr shift and 255) * (tint ushr shift and 255) + 127) / 255
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    // Keep the original mapping across clipping and bitmap budget changes. An exact grid avoids
    // rounding a texel tie toward its neighbor when translating at a non-binary device density.
    private class SamplingAxis(
        private val start: Float,
        end: Float,
        clipStart: Float?,
        clipEnd: Float?,
        viewport: Int,
        private val scale: Double,
        private val physical: Boolean,
    ) {
        private val lower = maxOf(start, clipStart ?: start)
        private val upper = minOf(end, clipEnd ?: end)
        val origin = edge(lower, viewport)
        val length = edge(upper, viewport) - origin
        private val extent = end - start
        private val first = start * scale
        private val last = end * scale
        private val aligned = physical && alignedEdge(first, start) && alignedEdge(last, end)

        private fun edge(
            value: Float,
            viewport: Int,
        ): Double = ceil(value.toDouble().coerceIn(0.0, viewport.toDouble()) * scale - 0.5)

        private fun alignedEdge(
            pixel: Double,
            logical: Float,
        ): Boolean = pixel == floor(pixel) && pixel / scale == logical.toDouble()

        // Each bounded axis is sampled once per draw. Negative indices leave uncovered centers transparent.
        fun texels(
            count: Int,
            sourceStart: Float,
            sourceEnd: Float,
            reversed: Boolean,
        ): IntArray {
            val step = length / count
            val span = sourceEnd - sourceStart
            val minimum = floor(sourceStart).toInt()
            val maximum = ceil(sourceEnd).toInt() - 1
            return IntArray(count) { index ->
                val center = origin + (index + 0.5) * step
                val logical = center / scale
                if (logical < lower || upper <= logical) return@IntArray -1
                val distance = sourceDistance(center, logical, span)
                floor(if (reversed) sourceEnd - distance else sourceStart + distance).toInt().coerceIn(minimum, maximum)
            }
        }

        // Multiply before division so exact texel boundaries survive non-binary ratios in either direction.
        private fun sourceDistance(
            center: Double,
            logical: Double,
            span: Float,
        ): Double {
            if (aligned) return (center - first) * span / (last - first)
            val sample = if (physical) logical else floor(logical) + 0.5
            return (sample - start) * span / extent
        }
    }

    private fun bitmapSize(
        columns: Double,
        rows: Double,
        maxPixels: Int,
    ): IntSize {
        var width = columns
        var height = rows
        // Reduce backing storage only. CSS coverage and the original source mapping stay unchanged.
        while (maxPixels < width * height || MAX_AXIS < width || MAX_AXIS < height) {
            width = maxOf(1.0, floor(width / 2.0))
            height = maxOf(1.0, floor(height / 2.0))
        }
        return IntSize(width.toInt(), height.toInt())
    }

    /**
     * Editor frames need the complete source bitmap for CSS slicing.
     */
    fun canEncode(size: IntSize): Boolean = size.width <= MAX_AXIS && size.height <= MAX_AXIS && size.width.toLong() * size.height <= FRAME_PIXELS

    /**
     * Encodes a small custom editor frame as an owned CSS image without external URLs.
     */
    fun dataUrl(image: DrawImage): String {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        return try {
            canvas.width = image.size.width
            canvas.height = image.size.height
            val context = checkNotNull(canvas.getContext("2d") as? CanvasRenderingContext2D)
            val pixels = context.createImageData(image.size.width.toDouble(), image.size.height.toDouble())
            val output = WebImagePixels(pixels.data)
            for (y in 0 until image.size.height) {
                for (x in 0 until image.size.width) {
                    output[y * image.size.width + x] = image.argbAt(x, y)
                }
            }
            context.putImageData(pixels, 0.0, 0.0)
            canvas.toDataURL()
        } finally {
            canvas.width = 0
            canvas.height = 0
        }
    }
}

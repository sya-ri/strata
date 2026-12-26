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
import org.khronos.webgl.Uint8ClampedArray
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
    @Suppress("CyclomaticComplexMethod", "ComplexCondition", "LoopWithTooManyJumpStatements") // Half-open coverage and discard branches follow the portable sampled-image contract.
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

        fun edge(
            value: Float,
            extent: Int,
        ): Double = ceil(value.toDouble().coerceIn(0.0, extent.toDouble()) * scale - 0.5)
        val left = edge(maxOf(destination.left, clip?.left ?: destination.left), viewport.width)
        val top = edge(maxOf(destination.top, clip?.top ?: destination.top), viewport.height)
        val columns = edge(minOf(destination.right, clip?.right ?: destination.right), viewport.width) - left
        val rows = edge(minOf(destination.bottom, clip?.bottom ?: destination.bottom), viewport.height) - top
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
        // Clear the old height before resizing so an intermediate bitmap cannot exceed the budget.
        canvas.height = 0
        canvas.width = width
        canvas.height = height
        canvas.style.left = "${left / scale}px"
        canvas.style.top = "${top / scale}px"
        canvas.style.width = "${columns / scale}px"
        canvas.style.height = "${rows / scale}px"
        canvas.style.setProperty("image-rendering", "pixelated")
        val context = canvas.getContext("2d") as? CanvasRenderingContext2D ?: return
        val pixels = context.createImageData(width.toDouble(), height.toDouble())
        val stepX = columns / width
        val stepY = rows / height
        val reverseX = orientation == SampledImageOrientation.FlipHorizontal || orientation == SampledImageOrientation.FlipBoth
        val reverseY = orientation == SampledImageOrientation.FlipVertical || orientation == SampledImageOrientation.FlipBoth
        val horizontal = SamplingAxis(destination.left, destination.right, scale, physicalSampling)
        val vertical = SamplingAxis(destination.top, destination.bottom, scale, physicalSampling)
        for (y in 0 until height) {
            val centerY = top + (y + 0.5) * stepY
            val py = centerY / scale
            val fy = vertical.fraction(centerY, py)
            for (x in 0 until width) {
                val centerX = left + (x + 0.5) * stepX
                val px = centerX / scale
                if (px < destination.left || destination.right <= px || py < destination.top || destination.bottom <= py) continue
                if (clip != null && (px < clip.left || clip.right <= px || py < clip.top || clip.bottom <= py)) continue
                val fx = horizontal.fraction(centerX, px)
                val sx = floor(if (reverseX) source.right - fx * source.width else source.left + fx * source.width).toInt().coerceIn(floor(source.left).toInt(), ceil(source.right).toInt() - 1)
                val sy = floor(if (reverseY) source.bottom - fy * source.height else source.top + fy * source.height).toInt().coerceIn(floor(source.top).toInt(), ceil(source.bottom).toInt() - 1)
                val argb = image.argbAt(sx, sy)
                val alpha = (argb ushr 24) / 255.0 * (tint.value ushr 24) / 255.0
                if (alpha < cutoff) continue
                val offset = (y * width + x) * 4
                writeChannel(pixels.data, offset, (argb ushr 16 and 255) * (tint.value ushr 16 and 255) / 255.0)
                writeChannel(pixels.data, offset + 1, (argb ushr 8 and 255) * (tint.value ushr 8 and 255) / 255.0)
                writeChannel(pixels.data, offset + 2, (argb and 255) * (tint.value and 255) / 255.0)
                writeChannel(pixels.data, offset + 3, alpha * 255.0)
            }
        }
        context.putImageData(pixels, 0.0, 0.0)
    }

    // Keep the original mapping across clipping and bitmap budget changes. An exact grid avoids
    // rounding a texel tie toward its neighbor when translating at a non-binary device density.
    private class SamplingAxis(
        private val start: Float,
        end: Float,
        scale: Double,
        private val physical: Boolean,
    ) {
        private val extent = end - start
        private val first = start * scale
        private val last = end * scale
        private val aligned = physical && alignedEdge(first, start, scale) && alignedEdge(last, end, scale)

        private fun alignedEdge(
            pixel: Double,
            logical: Float,
            scale: Double,
        ): Boolean = pixel == floor(pixel) && pixel / scale == logical.toDouble()

        fun fraction(
            center: Double,
            logical: Double,
        ): Double {
            if (aligned) return (center - first) / (last - first)
            val sample = if (physical) logical else floor(logical) + 0.5
            return (sample - start) / extent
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
            image.copyArgb().forEachIndexed { index, argb ->
                val offset = index * 4
                writeChannel(pixels.data, offset, (argb ushr 16 and 255).toDouble())
                writeChannel(pixels.data, offset + 1, (argb ushr 8 and 255).toDouble())
                writeChannel(pixels.data, offset + 2, (argb and 255).toDouble())
                writeChannel(pixels.data, offset + 3, (argb ushr 24).toDouble())
            }
            context.putImageData(pixels, 0.0, 0.0)
            canvas.toDataURL()
        } finally {
            canvas.width = 0
            canvas.height = 0
        }
    }
}

private fun writeChannel(
    data: Uint8ClampedArray,
    index: Int,
    value: Double,
): Unit = js("data[index] = value")

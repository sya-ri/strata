package dev.s7a.strata.runtime.web

import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import kotlin.js.JsAny

/**
 * Counts browser PNG exports and records detached pixels for a synchronous editor render.
 * Closing restores the original element factory even when an injected failure escapes the render.
 */
internal class CanvasEncodingProbe : AutoCloseable {
    /**
     * Browser-owned allocation or export boundary selected for deterministic failure controls.
     */
    internal enum class FailurePoint { None, Context, Pixels, Encode }

    private val originalDescriptor = creatorDescriptor()
    private val originalCreate = elementFactory()

    var encodings: Int = 0
        private set

    var lastPixels: IntArray = IntArray(0)
        private set

    val canvases = mutableListOf<HTMLCanvasElement>()
    val failure = IllegalStateException("browser encoding failure")
    var failurePoint = FailurePoint.None

    init {
        replaceCreator { name ->
            val element = originalCreate(name)
            if (element is HTMLCanvasElement) observe(element)
            element
        }
    }

    private fun observe(canvas: HTMLCanvasElement) {
        canvases += canvas
        val fail = { throw failure }
        when (failurePoint) {
            FailurePoint.Context -> replaceContext(canvas, fail)
            FailurePoint.Pixels -> replaceImageData(context(canvas), fail)
            FailurePoint.None, FailurePoint.Encode -> Unit
        }
        val encode = encoder(canvas)
        replaceEncoder(canvas) {
            if (failurePoint == FailurePoint.Encode) fail()
            val result = encode()
            val pixels = context(canvas).getImageData(0.0, 0.0, canvas.width.toDouble(), canvas.height.toDouble()).data
            lastPixels =
                IntArray(canvas.width * canvas.height) { index ->
                    val offset = index * 4
                    (pixels.unsigned(offset + 3) shl 24) or (pixels.unsigned(offset) shl 16) or
                        (pixels.unsigned(offset + 1) shl 8) or pixels.unsigned(offset + 2)
                }
            encodings += 1
            result
        }
    }

    private fun context(canvas: HTMLCanvasElement): CanvasRenderingContext2D = checkNotNull(canvas.getContext("2d") as? CanvasRenderingContext2D)

    override fun close() {
        restoreCreator(originalDescriptor)
    }
}

private fun creatorDescriptor(): JsAny? = js("Object.getOwnPropertyDescriptor(document, 'createElement') || null")

private fun elementFactory(): (String) -> HTMLElement = js("document.createElement.bind(document)")

private fun replaceCreator(create: (String) -> HTMLElement): Unit = js("document.createElement = create")

private fun restoreCreator(original: JsAny?): Unit = js("original ? Object.defineProperty(document, 'createElement', original) : Reflect.deleteProperty(document, 'createElement')")

private fun encoder(canvas: HTMLCanvasElement): () -> String = js("canvas.toDataURL.bind(canvas)")

private fun replaceEncoder(
    canvas: HTMLCanvasElement,
    encode: () -> String,
): Unit = js("canvas.toDataURL = encode")

private fun replaceContext(
    canvas: HTMLCanvasElement,
    fail: () -> Unit,
): Unit = js("canvas.getContext = fail")

private fun replaceImageData(
    context: CanvasRenderingContext2D,
    fail: () -> Unit,
): Unit = js("context.createImageData = fail")

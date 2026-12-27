package dev.s7a.strata.runtime.web

import kotlinx.browser.document
import kotlinx.coroutines.await
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.math.ceil

/**
 * One explicitly loaded browser font and its logical size.
 * The caller closes it after borrowing hosts; close removes its FontFace from this document.
 * This does not resolve a Minecraft font manifest or silently substitute a system font.
 */
public class WebFont private constructor(
    private var face: JsAny?,
    private val fontCss: String,
) : AutoCloseable {
    private var closed = false

    /**
     * A released face is unavailable for new declarations.
     */
    internal val availableCss: String? get() = if (closed) null else fontCss

    /**
     * Measures one string in logical pixels with this prepared face on the browser agent.
     * The result rounds up, matching retained native text measurement; closed fonts reject access.
     */
    public fun measure(text: String): Int {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val context = checkNotNull(canvas.getContext("2d") as? CanvasRenderingContext2D)
        context.font = checkNotNull(availableCss) { "The prepared Web font is closed." }
        val width = ceil(context.measureText(text).width)
        require(width.isFinite() && 0.0 <= width && width <= Int.MAX_VALUE) { "Web text width is not representable." }
        return width.toInt()
    }

    /**
     * Returns null when this face is closed or the browser cannot supply a representable width.
     */
    public fun measureOrNull(text: String): Int? = if (closed) null else readWebResourceOrNull { measure(text) }

    override fun close() {
        if (closed) return
        closed = true
        face?.let(::removeFace)
        face = null
    }

    /**
     * Owns preparation before a font can enter a resource snapshot.
     */
    public companion object {
        /**
         * Prepares an optional face with [load], returning null for invalid settings or failed browser loads.
         * Cancellation propagates and a successful result has the same ownership as [load].
         */
        public suspend fun loadOrNull(
            family: String,
            url: String,
            size: Int = 9,
        ): WebFont? = readWebResourceOrNull { load(family, url, size) }

        /**
         * Loads a licensed TTF/OTF/WOFF resource under an application-chosen unique family.
         * The URL follows browser CSP/CORS rules. Failed or cancelled loading installs no font.
         * Every required glyph must exist in the supplied face; applications own font coverage and resource-pack conversion.
         */
        public suspend fun load(
            family: String,
            url: String,
            size: Int = 9,
        ): WebFont {
            require(family.matches(Regex("[A-Za-z][A-Za-z0-9_-]*"))) { "Web font family must be a safe unique identifier." }
            require(url.isNotBlank() && 0 < size) { "Web font URL and size must be valid." }
            val face = loadFace(family, url).await()
            addFace(face)
            return WebFont(face, "${size}px '$family'")
        }
    }
}

private fun loadFace(
    family: String,
    url: String,
): Promise<JsAny> = js("new FontFace(family, 'url(' + JSON.stringify(url) + ')').load()")

private fun addFace(face: JsAny): Unit = js("document.fonts.add(face)")

private fun removeFace(face: JsAny): Unit = js("document.fonts.delete(face)")

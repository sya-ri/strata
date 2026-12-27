package dev.s7a.strata.runtime.web

import org.khronos.webgl.DataView
import org.khronos.webgl.Uint8ClampedArray

/**
 * Borrows the RGBA bytes of one canvas image for synchronous, row-major straight ARGB access.
 * The default big-endian DataView order keeps each pixel transfer to one browser call on either host byte order.
 */
internal class WebImagePixels(
    data: Uint8ClampedArray,
) {
    private val rgba = DataView(data.buffer, data.byteOffset, data.byteLength)

    /**
     * Reads the pixel at the zero-based linear [index].
     */
    operator fun get(index: Int): Int = rgba.getInt32(index * 4).rotateRight(8)

    /**
     * Replaces the pixel at [index] without premultiplying its channels.
     */
    operator fun set(
        index: Int,
        argb: Int,
    ) {
        rgba.setInt32(index * 4, argb.rotateLeft(8))
    }
}

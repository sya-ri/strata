package dev.s7a.strata.runtime.web

import org.khronos.webgl.Uint8ClampedArray
import org.khronos.webgl.get

/**
 * Reads a canvas channel as a number from 0 to 255 even when the DOM binding returns a signed byte.
 */
internal fun Uint8ClampedArray.unsigned(index: Int): Int = this[index].toUByte().toInt()

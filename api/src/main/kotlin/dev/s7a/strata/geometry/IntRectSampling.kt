package dev.s7a.strata.geometry

import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.jvm.JvmSynthetic

/**
 * Converts a nonempty integer region to sampling coordinates without including pixels outside it.
 * Use [allowInset] only when a fractional transform prevents an exact integer blit.
 * Returns null if no usable rectangle remains at the requested precision.
 */
@InternalStrataRuntimeApi
@JvmSynthetic
public fun IntRect.toSamplingRectOrNull(allowInset: Boolean): FloatRect? {
    if (width == 0 || height == 0) return null
    val x = left.toFloat()
    val y = top.toFloat()
    val endX = right.toFloat()
    val endY = bottom.toFloat()
    val exactHorizontal = x.toDouble() == left.toDouble() && endX.toDouble() == right.toDouble()
    val exactVertical = y.toDouble() == top.toDouble() && endY.toDouble() == bottom.toDouble()
    if (exactHorizontal && exactVertical) return FloatRect(x, y, endX, endY)
    if (allowInset.not()) return null
    val innerLeft = if (x.toDouble() < left) x.adjacent(1) else x
    val innerTop = if (y.toDouble() < top) y.adjacent(1) else y
    val innerRight = if (right < endX.toDouble()) endX.adjacent(-1) else endX
    val innerBottom = if (bottom < endY.toDouble()) endY.adjacent(-1) else endY
    return if (innerLeft < innerRight && innerTop < innerBottom) FloatRect(innerLeft, innerTop, innerRight, innerBottom) else null
}

// Only inexact integer conversions reach this path. They are finite and nonzero, with reversed bit ordering below zero.
private fun Float.adjacent(direction: Int): Float = Float.fromBits(toBits() + if (this < 0f) -direction else direction)

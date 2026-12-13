package dev.s7a.strata.internal

/**
 * Narrows an integer at a coordinate or extent boundary, rejecting values outside the Int range.
 */
internal fun Long.toIntExact(): Int {
    if (this < Int.MIN_VALUE.toLong() || Int.MAX_VALUE.toLong() < this) throw ArithmeticException("Integer overflow")
    return toInt()
}

/**
 * Keeps a composed layout extent or placement at the nearest representable logical coordinate.
 */
internal fun Long.toLayoutInt(): Int = coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

package dev.s7a.strata.runtime

import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.node.ChildTransform
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Accumulated positive uniform transform from one retained entry's local coordinates into root coordinates.
 *
 * The runtime owns this immutable value on the tree thread. Coordinates remain continuous until an API contract requires
 * integer bounds or pointer positions.
 *
 * @property scale finite positive local-to-root scale.
 * @property offset finite root-coordinate position of the local origin.
 * @property projected false when composition has lost its scale or origin and this subtree has no drawable area.
 */
internal data class TreeTransform(
    val scale: Double,
    val offset: DoubleOffset,
    private val projected: Boolean = true,
) {
    init {
        require(scale.isFinite() && 0.0 < scale) { "Tree transform scale must be finite and positive." }
    }

    /**
     * Composes one placed direct-child transform after this local-to-root transform.
     *
     * The child-local position is scaled first. The child offset and ordinary integer placement are then added in this
     * entry's local coordinates before applying this accumulated parent transform.
     *
     * @param placement ordinary child placement in this entry's local coordinates.
     * @param child transform from child-local coordinates relative to that placement.
     * @return accumulated child-local to root transform.
     * Composition outside the numeric domain collapses this branch until a new placement is supplied.
     */
    fun descend(
        placement: IntOffset,
        child: ChildTransform,
    ): TreeTransform {
        if (projected.not()) return this
        val nextScale = scale * child.scale
        val x = mapX(placement.x.toDouble() + child.offset.x)
        val y = mapY(placement.y.toDouble() + child.offset.y)
        if (nextScale <= 0.0 || nextScale.isFinite().not()) return Collapsed
        if (x.isFinite().not() || y.isFinite().not()) return Collapsed
        return TreeTransform(nextScale, DoubleOffset(x, y))
    }

    /**
     * Projects one local integer rectangle to an enclosing root-coordinate rectangle.
     *
     * Nonempty axes round outward. Empty axes remain empty at the floored transformed edge.
     *
     * @param local local half-open rectangle.
     * @return enclosing rectangle saturated at the representable coordinate limits.
     */
    fun enclosing(local: IntRect): IntRect {
        val leftValue = mapX(local.left.toDouble())
        val topValue = mapY(local.top.toDouble())
        val rightValue = mapX(local.right.toDouble())
        val bottomValue = mapY(local.bottom.toDouble())
        if (projected.not()) return IntRect(0, 0, 0, 0)
        val left = floor(leftValue).toInt()
        val top = floor(topValue).toInt()
        val right = if (leftValue < rightValue) ceil(rightValue).toInt() else left
        val bottom = if (topValue < bottomValue) ceil(bottomValue).toInt() else top
        // Preserve all representable non-negative viewport coordinates when the full span exceeds Int.
        return IntRect(boundedStart(left, right), boundedStart(top, bottom), right, bottom)
    }

    /**
     * Projects one local measured size to enclosing root-coordinate bounds.
     *
     * @param size non-negative local measured size.
     * @return enclosing root-coordinate bounds.
     */
    fun enclosing(size: IntSize): IntRect = enclosing(IntRect(0, 0, size.width, size.height))

    /**
     * Projects one local integer rectangle without quantizing its transformed edges.
     *
     * @param local local half-open rectangle.
     * @return finite fractional root-coordinate rectangle.
     */
    fun mapFractional(local: IntRect): FloatRect =
        floatRect(
            mapX(local.left.toDouble()),
            mapY(local.top.toDouble()),
            mapX(local.right.toDouble()),
            mapY(local.bottom.toDouble()),
            integerSource = true,
        )

    /**
     * Projects one local fractional rectangle without quantizing its transformed edges.
     *
     * @param local local half-open rectangle.
     * @return finite fractional root-coordinate rectangle.
     */
    fun mapFractional(local: FloatRect): FloatRect =
        floatRect(
            mapX(local.left.toDouble()),
            mapY(local.top.toDouble()),
            mapX(local.right.toDouble()),
            mapY(local.bottom.toDouble()),
        )

    /**
     * Tests one root-coordinate point against exact transformed local measured bounds.
     *
     * @param size non-negative local measured size.
     * @param position root-coordinate pointer position.
     * @return true when the inverse-mapped point is inside both half-open local axes.
     */
    fun contains(
        size: IntSize,
        position: IntOffset,
    ): Boolean {
        if (projected.not() || position.x == Int.MAX_VALUE || position.y == Int.MAX_VALUE) return false
        if (mapX(size.width.toDouble()) <= offset.x || mapY(size.height.toDouble()) <= offset.y) return false
        val localX = (position.x.toDouble() - offset.x) / scale
        val localY = (position.y.toDouble() - offset.y) / scale
        return 0.0 <= localX && localX < size.width.toDouble() && 0.0 <= localY && localY < size.height.toDouble()
    }

    /**
     * Inverse-maps one root-coordinate pointer position and floors it to the containing local logical cell.
     *
     * Capture preserves out-of-bounds coordinates up to the nearest representable integer endpoint.
     *
     * @param position root-coordinate pointer position.
     * @return floored local logical position.
     */
    fun localPosition(position: IntOffset): IntOffset =
        IntOffset(
            floor((position.x.toDouble() - offset.x) / scale).toInt(),
            floor((position.y.toDouble() - offset.y) / scale).toInt(),
        )

    /**
     * Whether the transform preserves integer edges within the root coordinate domain.
     */
    val integerTranslation: Boolean
        get() = projected && scale == 1.0 && offset.x.toInt().toDouble() == offset.x && offset.y.toInt().toDouble() == offset.y

    private fun mapX(value: Double): Double = offset.x + scale * value

    private fun mapY(value: Double): Double = offset.y + scale * value

    private fun floatRect(
        left: Double,
        top: Double,
        right: Double,
        bottom: Double,
        integerSource: Boolean = false,
    ): FloatRect {
        if (integerSource && (outsideCoordinates(left, right) || outsideCoordinates(top, bottom))) return FloatRect(0f, 0f, 0f, 0f)
        val x = left.toFloat()
        val y = top.toFloat()
        val endX = right.toFloat()
        val endY = bottom.toFloat()
        if (projected.not() || (endX - x).isFinite().not() || (endY - y).isFinite().not()) {
            return FloatRect(0f, 0f, 0f, 0f)
        }
        return FloatRect(x, y, endX, endY)
    }

    /**
     * Common accumulated transforms.
     */
    companion object {
        /**
         * Root transform that preserves logical coordinates.
         */
        val Identity: TreeTransform = TreeTransform(1.0, DoubleOffset.Zero)
        private val Collapsed = TreeTransform(1.0, DoubleOffset.Zero, projected = false)
    }
}

private fun outsideCoordinates(
    start: Double,
    end: Double,
): Boolean = Int.MAX_VALUE.toDouble() <= start || end <= Int.MIN_VALUE.toDouble()

private fun boundedStart(
    start: Int,
    end: Int,
): Int = maxOf(start.toLong(), end.toLong() - Int.MAX_VALUE).toInt()

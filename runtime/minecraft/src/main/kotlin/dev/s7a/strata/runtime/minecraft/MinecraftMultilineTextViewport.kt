package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntRect
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Separates natural glyph overhang from explicitly constrained display-text viewport axes.
 *
 * A loose constraint that contains the submitted ink adds no clip.
 * An exact extent or overflowing axis clips only that axis; the other axis retains its natural ink bearings.
 * A maximum line count omits later runs without cutting the final visible line's ink.
 */
internal object MinecraftMultilineTextViewport {
    /**
     * Computes an optional portable clip independently of the logical text's measured extent.
     *
     * @param layout current detached lines and conservative glyph bounds.
     * @param constraints parent constraints used for this layout.
     * @return local clip including unconstrained overhang, or null for naturally fitting text.
     * If the ink spans more than a portable rectangle can hold, the non-negative viewport takes priority.
     */
    @JvmSynthetic
    internal fun clipBounds(
        layout: MinecraftTextLayout,
        constraints: Constraints,
    ): IntRect? {
        val ink = layout.inkBounds() ?: MinecraftTextInkBounds(0.0, 0.0, layout.size.width.toDouble(), layout.size.height.toDouble())
        val clipX =
            constraints.maxWidth != Int.MAX_VALUE &&
                (constraints.minWidth == constraints.maxWidth || constraints.maxWidth.toDouble() < ink.right || layout.lines.any { constraints.maxWidth < it.run.nativeWidth })
        val clipY =
            constraints.maxHeight != Int.MAX_VALUE &&
                (constraints.minHeight == constraints.maxHeight || constraints.maxHeight.toDouble() < ink.bottom || constraints.maxHeight < layout.size.height)
        if (clipX.not() && clipY.not()) return null
        val right = if (clipX) constraints.maxWidth else ceil(maxOf(layout.size.width.toDouble(), ink.right)).toInt()
        val bottom = if (clipY) constraints.maxHeight else ceil(maxOf(layout.size.height.toDouble(), ink.bottom)).toInt()
        val left = if (clipX) 0 else floor(ink.left).toInt().coerceIn(right - Int.MAX_VALUE, 0)
        val top = if (clipY) 0 else floor(ink.top).toInt().coerceIn(bottom - Int.MAX_VALUE, 0)
        return IntRect(left, top, right, bottom)
    }
}

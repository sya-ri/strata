package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.render.PaintScope
import kotlin.jvm.JvmSynthetic

/**
 * Paints one profile button sprite at an arbitrary validated width.
 */
internal fun paintMinecraftButtonSprite(
    scope: PaintScope,
    sprite: MinecraftButtonSpriteSnapshot,
    width: Int,
) {
    val border = minOf(sprite.border, width / 2)
    val sourceHeight = 20
    if (border == 0) {
        val bounds = IntRect(0, 0, width, sourceHeight)
        scope.blitImage(sprite.image, bounds, bounds)
        return
    }
    scope.blitImage(sprite.image, IntRect(0, 0, border, sourceHeight), IntRect(0, 0, border, sourceHeight))
    if (border * 2 < width) {
        val centerSource =
            when (sprite.centerMode) {
                NineSliceCenterMode.Tiled -> IntRect(border, 0, minOf(width, sprite.image.size.width) - border, sourceHeight)
                NineSliceCenterMode.Stretched -> IntRect(border, 0, 200 - border, sourceHeight)
            }
        scope.blitImage(sprite.image, centerSource, IntRect(border, 0, width - border, sourceHeight))
    }
    scope.blitImage(
        sprite.image,
        IntRect(200 - border, 0, 200, sourceHeight),
        IntRect(width - border, 0, width, sourceHeight),
    )
}

/**
 * Keeps the native twenty-pixel surface inside compact controls without changing the ordinary draw list.
 */
@JvmSynthetic
internal fun PaintScope.paintControl(
    minimumPaintWidth: Int = 0,
    content: () -> Unit,
) {
    if (size.width == 0 || size.height == 0) return
    if (size.width < minimumPaintWidth || size.height < 20) {
        withClip(IntRect(0, 0, size.width, size.height), content)
    } else {
        content()
    }
}

/**
 * Preserves native label positioning while it fits and shows the leading glyphs on overflow.
 * The caller retains the complete label for semantics.
 */
@JvmSynthetic
internal fun MinecraftTextRun.paintControlLabel(
    scope: PaintScope,
    originX: Int,
    originY: Int,
    start: Int = 2,
    endInset: Int = 2,
) {
    val end = scope.size.width - endInset
    if (end <= start) return
    if (size.width <= end - start) {
        paint(scope, originX, originY)
    } else {
        val bounds = IntRect(start, 0, end, scope.size.height)
        scope.withClip(bounds) { paintVisible(scope, start, originY, bounds) }
    }
}

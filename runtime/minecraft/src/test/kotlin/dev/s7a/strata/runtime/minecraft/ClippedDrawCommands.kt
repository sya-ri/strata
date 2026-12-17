package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.runtime.render.DrawCommand

/**
 * Applies the same outer viewport to the reference and optimized draw commands in raster parity tests.
 */
internal fun List<DrawCommand>.clippedTo(viewport: IntRect): List<DrawCommand> =
    buildList {
        add(DrawCommand.PushClip(viewport))
        addAll(this@clippedTo)
        add(DrawCommand.PopClip)
    }

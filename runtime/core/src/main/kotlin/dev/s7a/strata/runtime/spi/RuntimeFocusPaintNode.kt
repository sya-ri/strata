package dev.s7a.strata.runtime.spi

import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Lets a runtime component paint its logical owner's focus without adding an input target.
 *
 * The retained engine invalidates the local display list when focus enters or leaves the component,
 * including when a modifier starts or stops accepting focus on the same owner.
 * The component owns neither the input target nor a second copy of its state.
 */
@InternalStrataRuntimeApi
public interface RuntimeFocusPaintNode : PaintNode {
    /**
     * Paints in the same local scope and phase as [PaintNode.paint].
     *
     * @param focused whether the placed component currently owns at least one accepting focus target.
     */
    public fun paint(
        scope: PaintScope,
        focused: Boolean,
    )

    /**
     * A standalone paint has no retained focus owner.
     */
    override fun paint(scope: PaintScope): Unit = paint(scope, focused = false)
}

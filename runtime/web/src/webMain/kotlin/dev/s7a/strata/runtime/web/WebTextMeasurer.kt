package dev.s7a.strata.runtime.web

import kotlinx.browser.document
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement

/**
 * Owns at most one detached measurement surface for a host on its browser agent.
 * Widths are always measured against the current font and text. Closing releases the surface.
 */
internal class WebTextMeasurer : AutoCloseable {
    private var context: CanvasRenderingContext2D? = null
    private var closed = false

    /**
     * Borrows the host's scratch context until the next measurement.
     * Callers must measure synchronously without retaining the context or changing its state.
     */
    fun forFont(font: String): CanvasRenderingContext2D {
        check(closed.not()) { "The host text measurer is closed." }
        val current = context ?: createContext().also { context = it }
        current.font = font
        return current
    }

    private fun createContext(): CanvasRenderingContext2D {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        canvas.width = 1
        canvas.height = 1
        return checkNotNull(canvas.getContext("2d") as? CanvasRenderingContext2D)
    }

    override fun close() {
        closed = true
        val canvas = context?.canvas ?: return
        context = null
        canvas.width = 0
        canvas.height = 0
    }
}

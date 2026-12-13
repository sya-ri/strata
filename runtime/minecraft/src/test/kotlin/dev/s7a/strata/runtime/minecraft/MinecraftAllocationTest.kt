@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onPress
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.runtime.headless.HeadlessImage
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.runtime.minecraft.MinecraftAllocationSample.Kind
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.runtime.spi.RuntimeUiFrame
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.ceil
import dev.s7a.strata.runtime.minecraft.MinecraftAllocationParent as Parent

/**
 * Independent pixel and input checks across 25 viewport pairs per fixture and parent.
 * The marker is inside the tested modifiers so the host exposes the actual leaf allocation.
 */
internal class MinecraftAllocationTest {
    private val profile = MinecraftProfileFixture.create()
    private val marker = ArgbColor(0xFF07B68A.toInt())
    private val time = FrameTime(0)

    @ParameterizedTest
    @EnumSource(Kind::class)
    fun allocatedContentSurvivesResizesAndReleasesResources(kind: Kind) {
        val natural = kind.preferred
        for (parent in Parent.entries) {
            val sample = MinecraftAllocationSample(kind)
            val rows = VirtualListState<Int>()
            val screen =
                parent.screen(natural, rows) { modifier ->
                    sample.emit(this, modifier.background(marker).onPress {})
                }
            createMinecraftUiHost(screen, profile).use { host ->
                host.attach()
                for (width in boundaries(natural.width)) {
                    for (height in boundaries(natural.height)) {
                        val viewport = IntSize(width, height)
                        val context = "$kind in $parent at $viewport"
                        val frame = host.frame(viewport, time)
                        assertEquals(viewport, frame.size, context)
                        val bounds = allocation(frame)
                        checkBounds(kind, parent, viewport, bounds, context)
                        assertEquals(bounds, allocation(host.frame(viewport, time)), context)
                        verifyOutput(sample, parent, frame, bounds, context)
                        verifyHit(host, viewport, bounds, context)
                    }
                }
                host.frame(natural, time)
                sample.expand()
                // A deferred row's external captures require explicit refresh within an unchanged window.
                if (parent == Parent.VirtualRow || parent == Parent.FilledVirtualRow) rows.refresh()
                val updated = host.frame(natural, time)
                verifyUpdate(sample, updated, parent)
                assertEquals(natural, updated.size)
            }
            assertEquals(0, sample.liveResources, "$kind after $parent")
        }
    }

    private fun verifyUpdate(
        sample: MinecraftAllocationSample,
        updated: RuntimeUiFrame,
        parent: Parent,
    ) {
        val semantics = updated.semantics.map { it.semantics }
        val longLabel = UiText.Literal("A longer label than the viewport")
        when (sample.kind) {
            Kind.Text -> {
                assertEquals(longLabel, semantics.single().label, parent.name)
            }

            Kind.TextField -> {
                assertEquals(UiText.Literal("A longer field value"), semantics.single().label, parent.name)
            }

            Kind.TextArea -> {
                assertEquals(UiText.Literal("A longer line\nAnd a second line"), semantics.single().value, parent.name)
            }

            Kind.VirtualList, Kind.SelectionList -> {
                assertTrue(semantics.any { it.label == longLabel }, parent.name)
            }

            Kind.NativeCanvas, Kind.Canvas, Kind.TiledImage -> {
                assertEquals(1, sample.liveResources, parent.name)
            }

            else -> {}
        }
    }

    private fun boundaries(natural: Int): List<Int> = listOf(natural, 1, natural + 8, 0, natural - 1)

    private fun allocation(frame: RuntimeUiFrame): IntRect? =
        frame.drawCommands
            .mapNotNull { command ->
                when {
                    command is DrawCommand.FillRectangle && command.color == marker -> {
                        command.bounds
                    }

                    command is DrawCommand.SampledImage && command.tint == marker -> {
                        val rect = command.destination
                        IntRect(rect.left.toInt(), rect.top.toInt(), ceil(rect.right).toInt(), ceil(rect.bottom).toInt())
                    }

                    else -> {
                        null
                    }
                }
            }.singleOrNull()

    @Suppress("CyclomaticComplexMethod") // Each placement policy has an independent coordinate oracle.
    private fun checkBounds(kind: Kind, parent: Parent, viewport: IntSize, actual: IntRect?, context: String) {
        val size = kind.preferred
        val w = viewport.width
        val h = viewport.height
        val naturalWidth = if (kind == Kind.ScrollArea) w else minOf(w, size.width)
        val naturalHeight = if (kind == Kind.ScrollArea || kind == Kind.Scrollbar) h else minOf(h, size.height)
        val expected =
            when (parent) {
                Parent.Root, Parent.Grid, Parent.Flow, Parent.Fill -> {
                    IntRect(0, 0, w, h)
                }

                Parent.Stack -> {
                    IntRect(0, 0, naturalWidth, naturalHeight)
                }

                Parent.Exact -> {
                    IntRect(0, 0, minOf(w, size.width + 3), minOf(h, size.height + 5))
                }

                Parent.Ranged -> {
                    IntRect(0, 0, maxOf(naturalWidth, minOf(w, size.width + 2)), minOf(h, size.height - 1))
                }

                Parent.FillWidth -> {
                    IntRect(0, 0, w, naturalHeight)
                }

                Parent.FillHeight -> {
                    IntRect(0, 0, naturalWidth, h)
                }

                Parent.PaddingInside -> {
                    inset(minOf(w, size.width), minOf(h, size.height))
                }

                Parent.PaddingOutside -> {
                    inset(minOf(w, size.width + 4), minOf(h, size.height + 4))
                }

                Parent.WeightedRow -> {
                    IntRect(0, 0, w / 2, h)
                }

                Parent.WeightedColumn -> {
                    IntRect(0, 0, w, h / 2)
                }

                Parent.VirtualRow, Parent.FilledVirtualRow -> {
                    val width = if (parent == Parent.FilledVirtualRow) w else naturalWidth
                    if (w == 0 || h == 0) null else IntRect(0, 0, width, size.height)
                }

                Parent.Scaled -> {
                    val scale = minOf(w.toDouble() / size.width, h.toDouble() / size.height)
                    if (scale == 0.0) null else IntRect(0, 0, ceil((size.width * scale).toFloat()).toInt(), ceil((size.height * scale).toFloat()).toInt())
                }
            }
        assertEquals(expected, actual, context)
    }

    private fun inset(
        w: Int,
        h: Int,
    ): IntRect = IntRect(2, 2, maxOf(2, w - 2), maxOf(2, h - 2))

    private fun verifyOutput(
        sample: MinecraftAllocationSample,
        parent: Parent,
        frame: RuntimeUiFrame,
        bounds: IntRect?,
        context: String,
    ) {
        val commands = frame.drawCommands
        val native = commands.filterIsInstance<DrawCommand.Platform>()
        val size = sample.kind.preferred
        val scaled = parent == Parent.Scaled && (bounds?.width != size.width || bounds.height != size.height)
        val visible = bounds != null && 0 < bounds.width && 0 < bounds.height
        val expectsPayload = sample.kind == Kind.NativeCanvas && visible && scaled.not()
        assertEquals(expectsPayload, native.isNotEmpty(), context)
        if (expectsPayload) {
            assertEquals(sample.payload, native.single().command, context)
            assertEquals(bounds, native.single().bounds, context)
            return
        }
        if (frame.size.width == 0 || frame.size.height == 0) return
        verifyPixels(frame, bounds, sample.kind, context)
        if (sample.kind == Kind.Text && bounds != null) {
            assertEquals(bounds, frame.semantics.single().bounds, context)
            assertEquals(
                UiText.Literal("AAAA"),
                frame.semantics
                    .single()
                    .semantics.label,
                context,
            )
        }
    }

    private fun verifyPixels(
        frame: RuntimeUiFrame,
        bounds: IntRect?,
        kind: Kind,
        context: String,
    ) {
        val commands = frame.drawCommands
        val pixels = rasterizeHeadless(commands, frame.size)
        if (bounds != null && 0 < bounds.width && 0 < bounds.height) {
            val scaled = commands.filterIsInstance<DrawCommand.SampledImage>().singleOrNull { it.tint == marker }?.destination
            if (scaled == null || (0.5f < scaled.width && 0.5f < scaled.height)) {
                assertTrue(pixels.argbAt(bounds.left, bounds.top) != 0, context)
            }
        }
        if (bounds != null) verifyOutside(pixels, bounds, kind, context)
    }

    private fun verifyOutside(
        pixels: HeadlessImage,
        bounds: IntRect,
        kind: Kind,
        context: String,
    ) {
        for (y in 0 until pixels.size.height) {
            for (x in 0 until pixels.size.width) {
                val pixel = pixels.argbAt(x, y)
                if (pixel == 0 || (x in bounds.left..<bounds.right && y in bounds.top..<bounds.bottom)) continue
                // Minecraft draws the two list separators just outside the clipped viewport.
                val expected =
                    if (kind == Kind.ScrollArea && x in bounds.left..<bounds.right) {
                        val separator = maxOf(2, ceil(2.0 * bounds.height / kind.preferred.height).toInt())
                        when (y) {
                            in (bounds.top - separator)..<bounds.top -> 0xFF121212.toInt()
                            in bounds.bottom..<(bounds.bottom + separator) -> 0xFF131313.toInt()
                            else -> 0
                        }
                    } else {
                        0
                    }
                assertEquals(expected, pixel, "$context at ($x, $y) outside $bounds")
            }
        }
    }

    private fun verifyHit(
        host: MinecraftUiHost,
        viewport: IntSize,
        bounds: IntRect?,
        context: String,
    ) {
        fun click(
            x: Int,
            y: Int,
        ): InputResult {
            val point = IntOffset(x, y)
            val result = host.dispatchPointer(PointerEvent.Press(point, PointerButton.Primary))
            host.dispatchPointer(PointerEvent.Release(point, PointerButton.Primary))
            return result
        }
        assertEquals(InputResult.Ignored, click(viewport.width, viewport.height), context)
        if (bounds == null || bounds.width == 0 || bounds.height == 0) {
            assertEquals(InputResult.Ignored, click(0, 0), context)
        } else {
            assertEquals(InputResult.Consumed, click(bounds.left, bounds.top), context)
        }
    }
}

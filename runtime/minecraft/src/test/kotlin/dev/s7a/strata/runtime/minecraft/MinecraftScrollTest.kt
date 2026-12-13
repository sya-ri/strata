@file:Suppress("DEPRECATION") // Compatibility overloads and regression coverage retain the deprecated screen entry points.

@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Row
import dev.s7a.strata.component.ScrollArea
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.Scrollbar
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.VirtualList
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onPointerEvent
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies independent profile-backed ScrollArea and Scrollbar components.
 */
internal class MinecraftScrollTest {
    @Test
    fun theFirstFrameUsesTheRequestedOffsetRegardlessOfWhichAreaMeasuresFirst() {
        for (longFirst in listOf(false, true)) {
            val state = ScrollState(initialOffset = 75.0)
            val screen =
                ScreenDefinition("Initial shared position") {
                    Row {
                        for (long in listOf(longFirst, longFirst.not())) {
                            ScrollArea(state, Modifier.size(100, 100)) {
                                Spacer(Modifier.size(100, if (long) 200 else 110).background(contentColor))
                            }
                        }
                    }
                }
            createMinecraftUiHost(screen, MinecraftProfileFixture.create()).use { host ->
                host.attach()
                val frame = host.frame(IntSize(200, 100))
                assertEquals(75.0, state.metrics.offset)
                val tops = frame.drawCommands.filterIsInstance<DrawCommand.FillRectangle>().map { it.bounds.top }
                assertEquals(listOf(-73, -12), tops.sorted())
            }
        }
    }

    @Test
    fun aListAndAnAreaKeepIndependentGeometryInEitherSiblingOrder() {
        for (listFirst in listOf(false, true)) {
            val state = VirtualListState<Int>()
            val extent = mutableStateOf(80)
            val items = mutableListOf<Int>()
            val screen =
                ScreenDefinition("Shared position") {
                    Row {
                        for (list in listOf(listFirst, listFirst.not())) {
                            if (list) {
                                VirtualList(
                                    itemCount = 1,
                                    itemAt = { it },
                                    keyAt = { it },
                                    state = state,
                                    viewportSize = IntSize(30, 30),
                                    rowHeight = 10,
                                ) { item ->
                                    items.add(item)
                                    Spacer(Modifier.size(30, 10).background(ArgbColor(0xff223344.toInt())))
                                }
                            } else {
                                ScrollArea(state.scrollState, Modifier.size(100, 100)) {
                                    Spacer(Modifier.size(100, extent.value))
                                }
                            }
                        }
                    }
                }
            createMinecraftUiHost(screen, ScrollAssets().profile()).use { host ->
                host.attach()
                val viewport = IntSize(130, 100)
                host.frame(viewport)
                assertEquals(0.0, state.scrollState.metrics.maximumOffset)
                extent.value = 200
                host.frame(viewport)
                assertEquals(104.0, state.scrollState.metrics.maximumOffset)
                val before = items.size
                state.scrollState.scrollTo(90.0)
                val frame = host.frame(viewport)
                assertEquals(
                    0,
                    frame.drawCommands
                        .filterIsInstance<DrawCommand.FillRectangle>()
                        .single()
                        .bounds.top,
                )
                assertEquals(before, items.size)
                assertEquals(90.0, state.scrollState.metrics.offset)
            }
        }
    }

    @Test
    fun shortTracksSupportContentChangesAndDiscardOldDrags() {
        val assets = ScrollAssets()
        val state = mutableStateOf(ScrollState())
        val extent = mutableStateOf(0)
        val viewport = IntSize(106, 20)
        val host =
            createMinecraftUiHost(
                ScreenDefinition("compact scrolling") {
                    Row {
                        ScrollArea(state.value, Modifier.size(100, 20)) {
                            Spacer(Modifier.size(80, extent.value))
                        }
                        Scrollbar(state.value, Modifier.size(6, 20))
                    }
                },
                assets.profile(),
            )
        host.use {
            host.attach()
            host.frame(viewport)
            extent.value = 100
            val frame = host.frame(viewport)
            val thumb = frame.drawCommands.filterIsInstance<DrawCommand.BlitImage>().filter { it.image === assets.scrollbarThumb }
            assertTrue(thumb.isNotEmpty())
            assertEquals(16, thumb.sumOf { it.destination.height })
            val start = IntOffset(102, 1)
            val end = IntOffset(102, 19)
            val press = PointerEvent.Press(start, PointerButton.Primary)
            val drag = PointerEvent.Drag(end, PointerButton.Primary, 0.0, 18.0)
            val release = PointerEvent.Release(end, PointerButton.Primary)
            host.dispatchPointer(press)
            extent.value = 0
            host.frame(viewport)
            host.dispatchPointer(drag)
            extent.value = 100
            host.frame(viewport)
            host.dispatchPointer(drag)
            host.dispatchPointer(release)
            assertEquals(0.0, state.value.metrics.offset)
            host.dispatchPointer(press)
            state.value = ScrollState(8.0)
            host.frame(viewport)
            host.dispatchPointer(drag)
            host.dispatchPointer(release)
            assertEquals(8.0, state.value.metrics.offset)
            host.dispatchPointer(press)
            host.dispatchPointer(drag)
            host.dispatchPointer(release)
            assertEquals(84.0, state.value.metrics.offset)
            host.frame(viewport)
        }
    }

    @Test
    fun nestedUnboundedAreaUsesContentAndOnlyTheOuterViewportScrolls() {
        val outer = ScrollState()
        val inner = ScrollState()
        val host =
            createMinecraftUiHost(
                ScreenDefinition("nested scrolling") {
                    ScrollArea(outer, Modifier.size(40, 20)) {
                        ScrollArea(inner) { Spacer(Modifier.size(20, 54)) }
                    }
                },
                MinecraftProfileFixture.create(),
            )
        host.use {
            host.attach()
            host.frame(IntSize(40, 20))
            assertEquals(58, inner.metrics.viewportExtent)
            assertFalse(inner.metrics.canScroll)
            assertEquals(42.0, outer.scrollTo(100.0))
            host.frame(IntSize(40, 20))
        }
    }

    @Test
    fun replacingTheStatePublishesGeometryBeforeFurtherInput() {
        val state = mutableStateOf(ScrollState(initialOffset = 18.0))
        val host =
            createMinecraftUiHost(
                ScreenDefinition("replaced scroll state") {
                    ScrollArea(state.value, modifier = Modifier.size(100, 60)) {
                        Spacer(Modifier.size(80, 180).background(contentColor))
                    }
                },
                MinecraftProfileFixture.create(),
            )
        host.use {
            host.attach()
            host.frame(IntSize(100, 60))
            val replacement = ScrollState(initialOffset = 80.0)
            state.value = replacement
            val frame = host.frame(IntSize(100, 60))
            assertEquals(60, replacement.metrics.viewportExtent)
            assertEquals(184, replacement.metrics.contentExtent)
            assertEquals(
                -78,
                frame.drawCommands
                    .filterIsInstance<DrawCommand.FillRectangle>()
                    .single()
                    .bounds.top,
            )
            host.dispatchPointer(PointerEvent.Scroll(IntOffset(20, 20), 0.0, -1_000.0))
            assertEquals(0.0, replacement.metrics.offset)
            host.dispatchPointer(PointerEvent.Press(IntOffset(20, 20), PointerButton.Primary))
            host.dispatchPointer(PointerEvent.Drag(IntOffset(20, 0), PointerButton.Primary, 0.0, -20.0))
            host.dispatchPointer(PointerEvent.Release(IntOffset(20, 0), PointerButton.Primary))
            assertEquals(20.0, replacement.metrics.offset)
        }
    }

    @Test
    fun consecutiveScrollThenMoveOrPressUsesFreshHitGeometryWithoutAFrame() {
        val position = IntOffset(20, 20)
        for (next in listOf(PointerEvent.Move(position), PointerEvent.Press(position, PointerButton.Primary))) {
            val state = ScrollState()
            val observed = ArrayList<Pair<PointerEvent, IntOffset>>()
            val host =
                createMinecraftUiHost(
                    ScreenDefinition("continuous scroll") {
                        ScrollArea(state, modifier = Modifier.size(100, 50)) {
                            Spacer(
                                modifier =
                                    Modifier.size(80, 180).background(contentColor).onPointerEvent { event, local ->
                                        if (event is PointerEvent.Scroll) {
                                            InputResult.Ignored
                                        } else {
                                            observed.add(event to local)
                                            if (event is PointerEvent.Press) state.scrollTo(0.0)
                                            InputResult.Consumed
                                        }
                                    },
                            )
                        }
                    },
                    MinecraftProfileFixture.create(),
                )
            host.attach()
            host.frame(IntSize(100, 50))
            assertEquals(InputResult.Consumed, host.dispatchPointer(PointerEvent.Scroll(position, 0.0, 1.0)))
            assertEquals(9.0, state.metrics.offset)
            assertEquals(InputResult.Consumed, host.dispatchPointer(next))
            if (next is PointerEvent.Press) {
                assertTrue(observed.isEmpty())
                val release = PointerEvent.Release(position, PointerButton.Primary)
                assertEquals(InputResult.Consumed, host.dispatchPointer(release))
                assertEquals(next to IntOffset(10, 27), observed.first())
                assertEquals(release to IntOffset(10, 18), observed.last())
            } else {
                assertEquals(next to IntOffset(10, 27), observed.last())
            }
            val committed = host.frame(IntSize(100, 50))
            assertEquals(
                2 - state.metrics.offset.toInt(),
                committed.drawCommands
                    .filterIsInstance<DrawCommand.FillRectangle>()
                    .single()
                    .bounds.top,
            )
            host.close()
        }
    }

    @Test
    fun extremeScrollSurfacesBoundTileExpansionAndOmitAnUnrepresentableFooter() {
        val state = ScrollState()
        val profile = MinecraftProfileFixture.create()
        val size = IntSize(Int.MAX_VALUE, Int.MAX_VALUE)
        createMinecraftUiHost(
            ScreenDefinition("surface") { ScrollArea(state) { Spacer(Modifier.size(1, 1)) } },
            profile,
        ).use { host ->
            host.attach()
            val tiles = host.frame(size).drawCommands.filterIsInstance<DrawCommand.BlitImage>()
            assertEquals(2, tiles.size)
            assertEquals(IntRect(0, 0, size.width, size.height), tiles.first().destination)
            assertEquals(IntRect(0, -2, size.width, 0), tiles.last().destination)
        }
        val origin = state.observeViewport {}
        state.updateGeometry(100, 200, origin)
        createMinecraftUiHost(ScreenDefinition("track") { Scrollbar(state) }, profile).use { host ->
            host.attach()
            val tiles = host.frame(IntSize(6, Int.MAX_VALUE)).drawCommands.filterIsInstance<DrawCommand.BlitImage>()
            assertEquals(2, tiles.size)
            assertEquals(IntRect(0, 0, 6, Int.MAX_VALUE), tiles.first().destination)
            assertEquals(Int.MAX_VALUE / 2, tiles.last().destination.height)
        }
        origin.close()
    }

    @Test
    fun areaAndSeparatelyPlacedScrollbarShareOneState() {
        val assets = ScrollAssets()
        val state = ScrollState()
        val host = host(assets.profile(), state, includeScrollbar = true)
        host.attach()

        val initial = host.frame(viewport)
        assertEquals(94, state.metrics.viewportExtent)
        assertEquals(184, state.metrics.contentExtent)
        assertTrue(state.metrics.canScroll)
        val initialThumb = initial.drawCommands.filterIsInstance<DrawCommand.BlitImage>().filter { it.image === assets.scrollbarThumb }
        assertTrue(initialThumb.isNotEmpty())

        assertEquals(InputResult.Consumed, host.dispatchPointer(PointerEvent.Scroll(IntOffset(20, 20), 0.0, 1.0)))
        val scrolled = host.frame(viewport)
        assertEquals(9.0, state.metrics.offset)
        assertEquals(
            IntRect(15, -7, 285, 173),
            scrolled.drawCommands
                .filterIsInstance<DrawCommand.FillRectangle>()
                .single()
                .bounds,
        )
        val movedThumb = scrolled.drawCommands.filterIsInstance<DrawCommand.BlitImage>().filter { it.image === assets.scrollbarThumb }
        assertFalse(initialThumb.first().destination == movedThumb.first().destination)
        host.close()
    }

    @Test
    fun areaWorksWithoutScrollbarAndSupportsProgrammaticMovement() {
        val state = ScrollState(initialOffset = 18.0)
        val host = host(MinecraftProfileFixture.create(), state, includeScrollbar = false)
        host.attach()

        val initial = host.frame(IntSize(300, 94))
        assertEquals(18.0, state.metrics.offset)
        assertTrue(
            initial.drawCommands
                .filterIsInstance<DrawCommand.FillRectangle>()
                .single()
                .bounds.top < 0,
        )
        state.scrollTo(Double.MAX_VALUE)
        host.frame(IntSize(300, 94))
        assertEquals(state.metrics.maximumOffset, state.metrics.offset)
        host.close()
    }

    @Test
    fun detachedScrollbarCanDragTheLinkedArea() {
        val state = ScrollState()
        val host = host(MinecraftProfileFixture.create(), state, includeScrollbar = true)
        host.attach()
        host.frame(viewport)

        assertEquals(InputResult.Consumed, host.dispatchPointer(PointerEvent.Press(IntOffset(308, 10), PointerButton.Primary)))
        assertEquals(
            InputResult.Consumed,
            host.dispatchPointer(PointerEvent.Drag(IntOffset(308, 30), PointerButton.Primary, 0.0, 20.0)),
        )
        assertTrue(0.0 < state.metrics.offset)
        host.frame(viewport)
        assertEquals(InputResult.Consumed, host.dispatchPointer(PointerEvent.Release(IntOffset(308, 30), PointerButton.Primary)))
        host.close()
    }

    @Test
    fun nonScrollableStateSuppressesIndependentScrollbarPixels() {
        val assets = ScrollAssets()
        val state = ScrollState()
        val host =
            createMinecraftUiHost(
                ScreenDefinition("scroll") {
                    Row(spacing = 8) {
                        ScrollArea(state, modifier = Modifier.size(100, 40)) {
                            Spacer(modifier = Modifier.size(80, 20).background(contentColor))
                        }
                        Scrollbar(state, modifier = Modifier.size(6, 40))
                    }
                },
                assets.profile(),
            )
        host.attach()
        val frame = host.frame(IntSize(114, 40))
        val images = frame.drawCommands.filterIsInstance<DrawCommand.BlitImage>().map { it.image }
        assertTrue(images.none { it === assets.scrollbarBackground || it === assets.scrollbarThumb })
        host.close()
    }

    private fun host(
        profile: MinecraftUiProfile,
        state: ScrollState,
        includeScrollbar: Boolean,
    ): MinecraftUiHost =
        createMinecraftUiHost(
            ScreenDefinition("scroll") {
                Row(spacing = 8) {
                    ScrollArea(state, modifier = Modifier.size(300, 94)) {
                        Spacer(modifier = Modifier.size(270, 180).background(contentColor))
                    }
                    if (includeScrollbar) {
                        Scrollbar(state, modifier = Modifier.size(6, 94))
                    }
                }
            },
            profile,
        )

    private class ScrollAssets {
        val listBackground: DrawImage = image(IntSize(16, 16), 0xFF101010.toInt())
        val headerSeparator: DrawImage = image(IntSize(32, 2), 0xFF202020.toInt())
        val footerSeparator: DrawImage = image(IntSize(32, 2), 0xFF303030.toInt())
        val scrollbarBackground: DrawImage = image(IntSize(6, 32), 0xFF404040.toInt())
        val scrollbarThumb: DrawImage = image(IntSize(6, 32), 0xFF505050.toInt())

        fun profile(): MinecraftUiProfile =
            MinecraftProfileFixture.create(
                listBackground = listBackground,
                listHeaderSeparator = headerSeparator,
                listFooterSeparator = footerSeparator,
                scrollbarBackground = scrollbarBackground,
                scrollbarThumb = scrollbarThumb,
            )
    }

    private companion object {
        val viewport = IntSize(314, 94)
        val contentColor = ArgbColor(0xFFABCDEF.toInt())

        fun image(
            size: IntSize,
            color: Int,
        ): DrawImage = createDrawImage(size, IntArray(Math.multiplyExact(size.width, size.height)) { color })
    }
}

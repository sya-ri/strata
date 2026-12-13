package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Column
import dev.s7a.strata.component.FlowRow
import dev.s7a.strata.component.Grid
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.component.VirtualList
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxHeight
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.fillMaxWidth
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.scaleToFit
import dev.s7a.strata.modifier.size
import dev.s7a.strata.modifier.sizeIn
import dev.s7a.strata.ui.UiDefinition

/**
 * Reuses each allocation policy with any one-root declaration, including a virtual row.
 */
internal enum class MinecraftAllocationParent {
    Root,
    Stack,
    Exact,
    Ranged,
    Fill,
    FillWidth,
    FillHeight,
    PaddingInside,
    PaddingOutside,
    WeightedRow,
    WeightedColumn,
    Grid,
    Flow,
    VirtualRow,
    FilledVirtualRow,
    Scaled,
    ;

    /**
     * Builds a fresh host definition with a stable list owner across all resizes.
     */
    @Suppress("CyclomaticComplexMethod") // Each branch supplies one independent parent or modifier order.
    fun screen(
        size: IntSize,
        rows: VirtualListState<Int>,
        content: UiScope.(Modifier) -> Unit,
    ): UiDefinition =
        UiDefinition {
            when (this@MinecraftAllocationParent) {
                Root -> {
                    content(Modifier)
                }

                Stack -> {
                    Stack { content(Modifier) }
                }

                Exact -> {
                    Stack { content(Modifier.size(size.width + 3, size.height + 5)) }
                }

                Ranged -> {
                    Stack { content(Modifier.sizeIn(minWidth = size.width + 2, maxHeight = size.height - 1)) }
                }

                Fill -> {
                    Stack { content(Modifier.fillMaxSize()) }
                }

                FillWidth -> {
                    Stack { content(Modifier.fillMaxWidth()) }
                }

                FillHeight -> {
                    Stack { content(Modifier.fillMaxHeight()) }
                }

                PaddingInside -> {
                    Stack { content(Modifier.size(size.width, size.height).padding(2)) }
                }

                PaddingOutside -> {
                    Stack { content(Modifier.padding(2).size(size.width, size.height)) }
                }

                WeightedRow -> {
                    Row {
                        content(Modifier.weight(1f).fillMaxHeight())
                        Spacer(Modifier.weight(1f))
                    }
                }

                WeightedColumn -> {
                    Column {
                        content(Modifier.weight(1f).fillMaxWidth())
                        Spacer(Modifier.weight(1f))
                    }
                }

                Grid -> {
                    Grid(columns = 1) { content(Modifier.fillMaxSize()) }
                }

                Flow -> {
                    FlowRow { content(Modifier.fillMaxSize()) }
                }

                VirtualRow, FilledVirtualRow -> {
                    val row = if (this@MinecraftAllocationParent == FilledVirtualRow) Modifier.fillMaxSize() else Modifier
                    VirtualList(listOf(1), { it }, rows, size.height, modifier = Modifier.fillMaxSize()) { content(row) }
                }

                Scaled -> {
                    content(Modifier.scaleToFit(size, Alignment.TopStart, allowUpscaling = true))
                }
            }
        }
}

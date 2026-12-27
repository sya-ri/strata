# Layout contract

Built-in containers measure children before arranging them within the size their parent allows.
The [layout guide](../guides/layout.md) shows how to choose a container and compose a screen.

## Constraints and natural size

Rows and columns measure fixed children with zero minimums and the incoming maximums.
For a nonempty row or column, the natural main-axis size is the sum of the measured child sizes on that axis plus `spacing * (childCount - 1)`.
The tallest child sets a row's natural height and the widest child sets a column's natural width.
The parent constraints limit the reported size, even for an empty container whose natural size is zero.

Stacks measure every child with zero minimums and unchanged incoming maximums.
The widest and tallest children determine the stack's natural width and height independently, subject to the parent constraints.
A grid fills fixed columns in row-major order, skips unoccupied columns and leaves the last row incomplete if necessary.
Each column takes the width of its widest child and each row the height of its tallest child.
Adding the track sizes and configured gaps gives the grid's natural size.
A spacer starts at `IntSize.Zero` and respects the incoming constraints.

Whenever a built-in container's measure or layout callback executes, it requests the corresponding operation exactly once for each direct child.
Clean retained passes may reuse cached geometry without invoking those callbacks.
No built-in layout clips paint or input overflow.

## Coordinate limits

Row, Column, FlowRow and Grid accumulate extents and offsets in `Long`.
When a composed size or placement exceeds the logical coordinate range, it saturates at the nearest representable `Int` boundary.
For example, a row of widths `Int.MAX_VALUE` and 1 with no gap reports a natural width of `Int.MAX_VALUE`.
Applying the parent constraints can reduce that size further.
Padding also limits the child extent plus insets to the largest representable size.

This behavior prevents distant content from wrapping back into the viewport.
Geometry constructors still validate their inputs and custom nodes must satisfy [measurement constraints](element-spi.md#measure-and-layout).
See the [layout arithmetic tests](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/LayoutArithmeticIntegrationTest.kt) and [grid tests](../../api/src/commonTest/kotlin/dev/s7a/strata/GridTrackMeasureTest.kt).

## FlowRow wrapping

FlowRow measures direct children once in declaration order with zero minimums and the unchanged incoming maximums.
Each child can use the full parent maximum width, even partway through a row.
If the next child's measured width plus `horizontalSpacing` fits exactly, it stays on that row.
Any excess starts a new row.
There is no spacing before the first or after the last child of a row, and wrapping never creates an empty row.
An unbounded maximum width produces one row.

Each row's height is its greatest measured child height.
The natural width is the widest row, and the natural height is the sum of row heights and `verticalSpacing` between rows.
The reported size is that natural size constrained by the parent, with empty content reporting the constrained zero size.
`fillMaxWidth()` expands the container to the available bounded width.

`horizontalArrangement` places each row's children within the final container width using the same integer rounding as Row.
Rows stack from the top without vertical distribution.
`verticalAlignment` aligns children inside their own row.
`FlowRowScope.align(VerticalAlignment)` overrides it for one direct child through parent data.
Wrapping never adds logical `Row` parents, so a child can move to another line and retain its identity and focus.

A fixed-size child must satisfy its incoming constraints even if that means starting another row.
A violation fails measurement.
`FlowRow` leaves overflowing rows visible below the reported height.
It computes row membership during measurement and placement without retaining a separate cache.
The scope offers no weights, item or row limits, or overflow controls.

## Weight allocation

When the main-axis maximum is bounded and positive finite weights are present, fixed children are measured first.
The available weighted extent is the maximum of zero and the parent maximum minus fixed extents and all fixed gaps.
Each weighted child receives its proportional share of that extent.
Strata computes weight sums and proportional shares in `Double` and stores allocations and remaining space as `Int`.
For each weighted child except the last, it rounds the share down and caps it at the remaining space.
The last weighted child takes the remainder.
All slots are non-negative and together consume the available weighted space.
Floating-point rounding can erase the effect of a very small relative weight.

`fill = true` measures a child at its exact slot, while `fill = false` supplies zero minimum and the slot maximum.
Unused space from a non-filling child is not redistributed.

When the main-axis maximum is unbounded, weighted children are measured intrinsically with loosened minimums and an unbounded main-axis maximum.
Proportional allocation and filling are ignored in that case.

## Arrangement and alignment

After measurement, subtract the actual child sizes and fixed gaps from the container size to get the remaining space (`slack`), with a minimum of zero.
Centering rounds down toward the start or top edge.
If the children overflow, they start at that edge and extend toward the end or bottom.

For each zero-based child index `i` among `n` children, distributed arrangements calculate the additional offset from the full slack.
The calculation uses `Long` intermediates for `Int` container sizes and child counts.

| Arrangement | Additional offset |
| --- | --- |
| `SpaceBetween` | `floor(slack * i / (n - 1))` when `1 < n`, otherwise zero |
| `SpaceAround` | `floor(slack * (2 * i + 1) / (2 * n))` |
| `SpaceEvenly` | `floor(slack * (i + 1) / (n + 1))` |

Rows and individual FlowRow rows use vertical cross-axis alignment, and columns use horizontal cross-axis alignment.
Stacks use typed two-axis alignment within the overlay extent.
Grids use typed two-axis alignment within each measured cell.
A direct child's innermost matching parent-data modifier overrides its container default.

Spacing changes invalidate measurement, including either spacing value on `FlowRow`.
Arrangement and container-default alignment changes invalidate layout.
Weight and child-alignment parent-data changes conservatively invalidate measurement.
Grid column-count or track-spacing changes invalidate measurement, while default or per-child cell alignment changes invalidate layout.
Equal property updates remain clean.

Custom layouts also follow the [Element SPI](element-spi.md) and [parent-data contract](modifier-spi.md#parent-data).

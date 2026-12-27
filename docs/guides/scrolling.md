# Scroll a panel or a long list

Use a [ScrollArea](../reference/components.md#scroll-area) to clip a group of controls and move it as one unit.
For many fixed-height rows, use a [VirtualList](../reference/components.md#virtual-list) to build only a window of items.
A [SelectionList](../reference/components.md#selection-list) adds selection to that pattern.

## Link a scrollbar

Create a `ScrollState` [outside reevaluated content](screens-and-state.md#own-component-state).
Give the area a bounded height and pass the same state to a [Scrollbar](../reference/components.md#scrollbar) beside it.
Compare the [list without a bar](../readme-demo/README.md#7-scroll-without-a-bar) with the [linked example](../readme-demo/README.md#8-add-a-linked-scrollbar).
Scrolling the list should move the thumb, and dragging the thumb should move the rows.

Use a separate `ScrollState` for each independent pane.
Views that share a state follow the same logical offset, clamped to each pane's own range.
A linked scrollbar reflects the longest live range, with the first measured pane winning ties.
A short pane stays at its end while a longer pane scrolls farther.
A position requested before the first measurement applies to all panes already attached, regardless of measurement order.
When the last measured pane leaves, the scrollbar becomes inactive and the position is kept for the next attachment.

## Keep controls usable inside a scroller

Minecraft `CycleButton` enables wheel navigation by default.
Pass `scrollEnabled = false` to keep pointer and keyboard activation while allowing wheel input to reach an enclosing scroll container.
`ScrollArea` and `VirtualList` support touch-style primary-button dragging from their content, including actionable rows and buttons.
A press waits for release before activating the same item; vertical motion at the configured threshold chooses scrolling and cancels that tap.
Horizontal movement beyond the same threshold cancels an ordinary tap, while horizontal controls such as Slider take over a horizontal drag and yield a vertical drag to the viewport.
Dragging continues outside the clip, and explicitly timed frames continue a released flick with exponential deceleration until it reaches a boundary or stops.
A new press, wheel input, keyboard navigation, input reset, scroll-state replacement, removal, or session detachment stops momentum; touching a moving viewport stops it without activating the touched item.
If a viewport collapses to zero width or height, its pending tap, drag and inertia end.
Restoring the viewport or replacing its state requires a new press to start scrolling again.

An independent `Scrollbar` supports track clicks and captures thumb drags, including movement outside its bounds.
Changing the content extent, viewport height, track height or linked state ends the drag.
Tracks shorter than two pixels cannot move the thumb.
An unbounded track requests 40 logical pixels, and an unbounded `ScrollArea` axis follows the content.
Give a nested area an explicit height to scroll it independently.

## Tune dragging and inertia

Configure primary-pointer dragging through the immutable sealed `DragScrollOptions` policy when constructing `ScrollState`.
A scrollable region defers a tap until release.
If scrolling or a layout change puts another target under the initial press, the pending tap or horizontal slider drag is cancelled.

The runtime compares all overlapping input candidates in dispatch order because a foreground observer can let the press through to the row beneath it.
An overlay that listens only for hover, movement or other mouse buttons leaves the primary drag with the underlying list or slider.
By default, `ScrollState()` and `ScrollState(initialOffset)` enable dragging and inertia with a threshold of four local pixels and an exponential decay rate of 9 per second.
Larger decay rates stop sooner; the threshold and decay rate must be finite and positive.
`Disabled` has no threshold or inertia fields; `Enabled` owns a threshold and an `Inertia.Disabled` or `Inertia.Enabled` policy.
Only `Inertia.Enabled` carries a decay rate, so disabled dragging cannot be combined with enabled inertia.
State and options belong outside reevaluated content, and replacing the state cancels gestures and inertia from the previous owner.

```kotlin
// Disable content dragging; wheel input and independent scrollbars still work.
val wheelOnly = ScrollState(dragScroll = DragScrollOptions.Disabled)

// Keep content dragging, but stop immediately on release.
val dragOnly = ScrollState(
    dragScroll = DragScrollOptions.Enabled(inertia = DragScrollOptions.Inertia.Disabled),
)

// Require more motion before scrolling and decelerate faster after release.
val tuned = ScrollState(
    dragScroll = DragScrollOptions.Enabled(
        dragThreshold = 8.0,
        inertia = DragScrollOptions.Inertia.Enabled(deceleration = 12.0),
    ),
)
val listState = VirtualListState<Int>(scrollState = tuned)
```

Pass these states through the existing `ScrollArea(state = wheelOnly, ...)` and `VirtualList(state = listState, ...)` parameters.
The [API-only configured scrolling example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ConfiguredScrollDefinition.kt) compiles all three policies with complete component calls.

## Size a virtual list

Omit `viewportSize` from `VirtualList` to use the bounded width and height allocated by its parent.

Multiple lists sharing one `VirtualListState` follow a common logical scroll position.
A jump uses the first attached view that can resolve it.
Use `tryRefresh()` to check that each attached model provided a valid count and anchor index.
An invalid revision keeps the previous selection and allows an identical select or clear request after the data is corrected.

For a list below a header or search field, put it directly in a bounded Column with `Modifier.weight(1f)`; the Column measures fixed siblings and spacing before assigning the remaining height.
The list resolves its viewport before constructing visible rows, retains its state through resize, and constructs no rows when either allocated extent is zero.
Each row reserves the viewport width and the configured row height.
When rows or their height change, the list restores the previous first visible key within the new viewport limits.
If the old offset no longer fits inside a shorter row, the last pixel of that row remains visible where possible.
Its child can use a smaller natural size, or `Modifier.fillMaxSize()` to occupy the full row.

## Refresh visible rows

Use [`Observe`](screens-and-state.md#observe-changing-regions) for an independently changing row region.
If the row factory reads external presentation state directly, call `refresh()` after a change to rebuild rows in the current window.

## Choose a viewport for unbounded or remote content

With no width limit, the list takes the width of the widest measured row.
With no height limit, it requests one row.
An explicit `viewportSize` supplies preferred dimensions for `VirtualList` and `SelectionList`.
The parent can shrink or expand the allocation.
Declaration-only remote hosts project a one-row window at the available width by default.
Supply an explicit viewport for a larger remote window.
The client can clip it further or leave additional space beyond the projected rows.

## Diagnose an empty window

Page sources longer than `Int.MAX_VALUE / rowHeight` rows because only that prefix fits the logical scroll range.
The default key lookup scans only this prefix.
For large sources, provide an indexed `indexOfKey` to avoid a linear scan.
A list shows no rows when the window would require more than 4,096 rows including overscan, or when a lookup encounters missing data or duplicate keys.
Use a smaller viewport or call `refresh()` after correcting the data.
Errors from row content still propagate to the UI owner.

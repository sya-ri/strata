# Scroll a panel or a long list

A [ScrollArea](../reference/components.md#scroll-area) clips a group of controls and moves them together.
For a long list of fixed-height rows, [VirtualList](../reference/components.md#virtual-list) builds just a window of items.
[SelectionList](../reference/components.md#selection-list) also tracks the selected row.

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

With dragging enabled, a primary press inside a `ScrollArea` or `VirtualList` can begin a scroll even on a button or actionable row.
The item activates on release if the press still counts as a tap on that item.
Vertical motion at the configured threshold starts scrolling and cancels the tap.
Horizontal motion past the threshold also cancels a tap, but a `Slider` can take a horizontal drag while leaving vertical drags to the viewport.

A drag continues outside the clip.
After a flick, explicitly timed frames slow the motion exponentially until it stops or hits a boundary.
A new press stops momentum without activating the item under the pointer.
Wheel input, keyboard navigation, input reset, state replacement, removal and session detachment also stop momentum.
If either viewport dimension falls to zero, the pending tap, drag and inertia end.
After a collapse or state replacement, scrolling by drag requires a new press.

An independent `Scrollbar` supports track clicks and captures thumb drags, including movement outside its bounds.
Changing the content extent, viewport height, track height or linked state ends the drag.
Tracks shorter than two pixels cannot move the thumb.
An unbounded track requests 40 logical pixels, and an unbounded `ScrollArea` axis follows the content.
Give a nested area an explicit height to scroll it independently.

## Tune dragging and inertia

Pass `DragScrollOptions` to `ScrollState` when you create it outside the declaration.
`ScrollState()` and `ScrollState(initialOffset)` enable dragging after four local pixels of motion and use an exponential decay rate of 9 per second.
A larger decay rate stops a flick sooner.
Both numbers must be finite and positive.

`DragScrollOptions.Disabled` removes the threshold and inertia settings.
`Enabled` takes a threshold and either `Inertia.Disabled` or `Inertia.Enabled`.
Only `Inertia.Enabled` takes a decay rate.
Replacing the state cancels gestures and inertia from the old state.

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

The first policy works with `ScrollArea(state = wheelOnly, ...)` and the tuned policy with `VirtualList(state = listState, ...)`.
The [configured scrolling example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ConfiguredScrollDefinition.kt) shows all three policies.

If scrolling or a layout change puts another target under the original press, the pending tap or horizontal slider drag is cancelled.
A foreground handler can let a press through to the row beneath, so the runtime compares all overlapping candidates in dispatch order.
An overlay that observes only hover, motion or other buttons leaves the primary drag to the list or slider underneath.

## Size a virtual list

Omit `viewportSize` from `VirtualList` to use the bounded width and height allocated by its parent.

For a list below a header or search field, make the list a direct child of a height-bounded `Column` and give it `Modifier.weight(1f)`.
The column measures fixed siblings and spacing before assigning the remaining height.
The list resolves its viewport before constructing visible rows, retains its state through resize, and constructs no rows when either allocated extent is zero.
Each row reserves the viewport width and the configured row height.
When rows or their height change, the list restores the previous first visible key within the new viewport limits.
If the old offset no longer fits inside a shorter row, the last pixel of that row remains visible where possible.
The child inside a row can use its smaller natural size or `Modifier.fillMaxSize()` to occupy the full row.

Lists sharing a `VirtualListState` follow a common logical scroll position.
The first attached view that can resolve a jump supplies the new offset.

## Refresh visible rows

Use [`Observe`](screens-and-state.md#observe-changing-regions) for an independently changing row region.
If the row factory reads external presentation state directly, call `refresh()` after a change to rebuild rows in the current window.

`VirtualListState.tryRefresh()` returns false if any attached view supplies an invalid count or anchor index, or the resolved row has the wrong key.
Every view keeps its previous window in that case.
`SelectionListState` also keeps its previous selection, so you can retry the same `select` or `clearSelection` request after correcting the data.

## Choose a viewport for unbounded or remote content

With no width limit, the list takes the width of the widest measured row.
With no height limit, it requests one row.
An explicit `viewportSize` supplies preferred dimensions for `VirtualList` and `SelectionList`.
The parent can shrink or expand the allocation.
Declaration-only remote hosts project a one-row window at the available width by default.
Supply an explicit viewport for a larger remote window.
The client can clip it further or leave additional space beyond the projected rows.

## Diagnose an empty window

Only the first `Int.MAX_VALUE / rowHeight` rows fit the logical scroll range.
Split longer sources into pages before passing them to a list.
The default key lookup scans only this prefix.
For large sources, provide an indexed `indexOfKey` to avoid a linear scan.
A list shows no rows when the window would require more than 4,096 rows including overscan, or when a lookup encounters missing data or duplicate keys.
Use a smaller viewport or call `refresh()` after correcting the data.
Errors from row content still propagate to the UI owner.

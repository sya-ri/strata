# Lay out a screen that fits

A waypoint name can grow as the player types.
The **Edit** button beside it should stay reachable.
Use a bounded row, give the button a preferred width and let the name [take the remaining space](#weight-allocation).
For two actions with equal priority, [wrap the buttons](#flowrow-wrapping) when the row becomes too narrow.

## Choose a container

| What needs to stay together? | Start with | Example |
| --- | --- | --- |
| A label and a nearby action on one line | [`Row`](../reference/components.md#row) | [A waypoint name and **Edit**](#keep-a-button-visible-beside-a-long-name) |
| A vertical sequence | [`Column`](../reference/components.md#column) | [Prompt, editor and actions](screens-and-state.md#declare-and-open-a-screen) |
| Controls that may continue on the next line | [`FlowRow`](../reference/components.md#flow-row) | Filters or two confirmation buttons |
| Cells that share column widths and row heights | [`Grid`](../reference/components.md#grid) | [Inventory slots](../examples/screens.md#screen-inventory) |
| Children aligned within the same rectangle | [`Stack`](../reference/components.md#stack) | [A centered panel that resizes with the viewport](#center-a-responsive-panel) |
| A deliberate empty or painted region | [`Spacer`](../reference/components.md#spacer) | A one-pixel divider with a background |

Use the parent's `spacing` for repeated gaps between siblings.
Use [padding](modifiers.md#size-and-padding) on the parent for space around the group.
If the whole group sits at the wrong edge, check its [arrangement and alignment](#arrangement-and-alignment).

## Keep a button visible beside a long name

This complete definition draws a centered card up to 220 logical pixels wide.
The caller supplies the name and decides what editing it should do.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.fillMaxWidth
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.widthIn
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/** Keeps Edit at the trailing edge while the name uses the remaining width. */
internal fun waypointCard(name: String, onEdit: () -> Unit): UiDefinition =
    UiDefinition("Waypoint") {
        Stack(Modifier.fillMaxSize().menuBackground(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier
                    .widthIn(max = 220)
                    .fillMaxWidth()
                    .background(ArgbColor(0xFF303030.toInt()))
                    .padding(8),
                spacing = 8,
                verticalAlignment = VerticalAlignment.Center,
            ) {
                Text(name, modifier = Modifier.weight(1f))
                Button("Edit", width = 60, modifier = Modifier.onActivate { onEdit() })
            }
        }
    }
```

Try a name longer than the card.
The default single-line label clips its display and keeps the full semantic text.
For names that must remain readable, allow [multiline text](text.md#multiline-display) and budget for the extra height.

## Container modifiers

Read the card's chain from the outside in.

1. `widthIn(max = 220)` caps the width available to the next modifier.
2. `fillMaxWidth()` takes that bounded width.
   Reversing these two operations can force the full viewport width before the cap gets a chance to apply.
3. `background(...)` paints the card, including its insets.
4. `padding(8)` removes eight logical pixels at each edge before the row measures its children.

The `Stack` fills the viewport and lets the card request less space than the screen.
Putting the width cap on a root that already receives an exact screen width would leave the root at that width.

## Weight allocation

The row first measures the unweighted button and reserves the gap.
The weighted label receives what remains after those costs and the card's insets.

| Viewport width | Card width | Inside the padding | Button and gap | Label |
| ---: | ---: | ---: | ---: | ---: |
| 320 | 220 | 204 | 68 | 136 |
| 164 | 164 | 148 | 68 | 80 |
| 84 | 84 | 68 | 68 | 0 |

At 84 pixels the button still fits and the label has disappeared.
Choose a vertical layout before reaching that point if the label is essential.
See the [player list walkthrough](../readme-demo/README.md#5-give-text-the-remaining-space) for the same technique with a head, two text lines and an invitation button.

`weight` comes from the enclosing `RowScope` or `ColumnScope`.
Place it on the direct child that should receive the allocation.
To add a subtitle, replace the single `Text` with a `Column` carrying `Modifier.weight(1f)` and put both lines of text inside it.
The outer row then allocates width to the whole column.
A weight on a text child inside the column would divide height instead.

Use positive finite weights.
Two equal weights in 101 remaining pixels receive 50 and 51 pixels.
The last weighted child gets the rounding remainder.
See the [weighted layout tests](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/WeightedLayoutIntegrationTest.kt) for cases with unequal weights, no spare pixels and unbounded constraints.
With `fill = false`, a child can use less than its share and its siblings keep their original allocations.
An unbounded main axis has no remaining extent to divide, so weighted children use their natural sizes.

For a fixed header above a long list, place the list directly in a height-bounded column with `Modifier.weight(1f)`.
See [virtual list sizing](scrolling.md#size-a-virtual-list) for scroll state and remote viewports.

## FlowRow wrapping

In the [waypoint editor](screens-and-state.md#declare-and-open-a-screen), replace the button row with `waypointActions(draft, onSave)` and remove the unused `canSave` variable.
Pass the original field state so the action can read the latest text.
The following helper keeps both buttons centered even when they wrap.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.FlowRow
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.width

/** Arranges the two actions on separate lines when their combined width will not fit. */
internal fun UiScope.waypointActions(draft: TextFieldState, onSave: (String) -> Unit) {
    val canSave = draft.value.isNotBlank()
    FlowRow(
        modifier = Modifier.width(164),
        horizontalSpacing = 4,
        verticalSpacing = 4,
        horizontalArrangement = Arrangement.Center,
    ) {
        Button("Cancel", width = 80, modifier = Modifier.onActivate { close() })
        Button(
            "Save",
            width = 80,
            enabled = canSave,
            modifier = Modifier.onActivate(canSave) {
                val name = draft.value.trim()
                if (name.isNotEmpty()) {
                    onSave(name)
                    close()
                }
            },
        )
    }
}
```

At 164 logical pixels, the two buttons and gap fit exactly.
At 163, **Save** moves to the next line and the group needs 44 pixels of height for two 20-pixel buttons and the four-pixel gap.
Try both sizes when checking a layout.
The [wrapping tests](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/FlowRowLayoutIntegrationTest.kt) also cover padding, zero-width children and changes to keyed items.

Each child is measured against the full available width.
Wrapping changes placement and keeps the same logical parent, so a focused child can move to another line without losing its identity.
With unbounded width, everything stays on one line.
`FlowRow` supports horizontal arrangement and vertical alignment within each line.
It has no weight or row limit.
Use a [scrolling viewport](scrolling.md) if additional lines can exceed the available height.

## Arrangement and alignment

Use arrangement to distribute space along a line and alignment to position the children across it.

| Goal | Setting |
| --- | --- |
| Center a column of controls vertically | `verticalArrangement = Arrangement.Center` on a column that has spare height |
| Position one button in the horizontal center of a column | `Modifier.align(HorizontalAlignment.Center)` on the button |
| Line up text and taller controls in a row | `verticalAlignment = VerticalAlignment.Center` on the row |
| Center an entire card | `contentAlignment = Alignment.Center` on a viewport-sized stack |
| Align one item within its grid cell | Use the grid scope's `Modifier.align(Alignment.Center)` on the item |

Child alignment takes precedence over the parent's default.
When several providers supply the same parent data, the innermost one wins.
If centering seems to have no effect, check for spare space.
A row only as wide as its contents has none to distribute.
Use `fillMaxWidth()` for a full-width row, or `fillMaxHeight()` for a full-height column.

## Constraints and natural size

A parent supplies minimum and maximum dimensions.
Each component chooses a size inside that range.
The parent then places the child within its own measured bounds.

- Rows add widths and gaps and take the tallest child's height.
  Columns do the same along the vertical axis.
- Stacks take the largest child width and height independently.
  Grids share the largest width in each column and the largest height in each row.
- Empty layouts start at zero and still respect the parent's minimums.
  A `Spacer` needs sizing, a weight or a parent minimum to reserve space.
- Buttons, tabs, checkboxes, cycle buttons and sliders request a positive width and a height of 20 logical pixels.
  Their actual bounds determine input.
  At a width of eight or less the slider handle occupies one pixel.
  At one pixel wide, the slider still accepts keyboard navigation even though the pointer has no room to travel.

A constrained container can still have overflowing children.
When the children require more space than the parent provides, arrangement starts at the leading edge.
Rows, columns, grids, stacks and wrapping rows allow paint and input beyond their own bounds.
Use a clipping viewport or a scroller to restrict both.
The [layout reference](../reference/layout.md) covers exact measurements, rounding and [coordinate limits](../reference/layout.md#coordinate-limits).

## Center a responsive panel

For a panel that switches from full size to half size, use the [compiled responsive panel](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyResponsivePanel.kt).
It defines a reusable `UiScope.ResponsivePanel` and a screen factory using the public [Modifier SPI](../reference/modifier-spi.md#extension-guide).

1. Copy the composition and its sizing modifier into the local client project.
2. Call `ResponsivePanel` at the root so its available space is the viewport.
   In a nested container the threshold applies to that smaller allocation.
3. Replace the example's colored `Spacer` with the form.
   Keep the outer stack for centering and the inner panel for clipping.
4. Resize across both dimensions of `minimumViewport`.
   Its default is 480 by 270.

| Available logical size | Panel | Reason |
| --- | --- | --- |
| 479 × 270 | 479 × 270 | Width is below the threshold. |
| 480 × 269 | 480 × 269 | Height is below the threshold. |
| 480 × 270 | 240 × 135 | Both dimensions meet the threshold. |
| 641 × 361 | 320 × 180 | Half of each dimension rounds down. |

The modifier chooses exact dimensions during measurement, so resizing can change the branch without recreating the screen.
It needs bounded axes, accepts a zero-sized viewport and clips painting and pointer input at the same edge.
The [panel tests](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/ResponsivePanelIntegrationTest.kt) cover these transitions and failure cases.

Fabric already reports the viewport in scaled GUI units.
A GUI scale change can cross the threshold even at the same physical window size.
Use the logical dimensions directly.
For artwork with a fixed internal coordinate system, [fit the design surface](modifiers.md#fit-a-design-surface).
For a server-owned UI, an application-defined modifier also needs [projection and a client implementation](../reference/declaration-projection.md).

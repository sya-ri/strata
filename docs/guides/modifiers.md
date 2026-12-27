# Make a control respond to input

Start with what a player should be able to do.
Use [`onActivate`](#activation) to perform an action, [typed component actions](#typed-component-actions) to react to a new value, or [pointer capture](#pointer-input-and-capture) to follow a drag beyond the original target.

A modifier chain also determines the rectangle each behavior sees.
`Modifier` alone is the empty chain.
Every extension returns a new chain, so pass that result to the component.
The first modifier is outermost and the last one sits next to the component.
For example, [moving `padding` before or after `onActivate`](#size-and-padding) changes the clickable area.

## Activation

A button supplies its appearance and semantics.
Add `onActivate` to handle a primary press and focused Enter or Space.
This helper gives callers control over placement and accepts the same enabled flag for both appearance and input.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate

/** Lets the player save a nonempty name with either the pointer or keyboard. */
internal fun UiScope.saveButton(
    draft: TextFieldState,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = draft.value.isNotBlank()
    Button(
        "Save",
        width = 80,
        enabled = enabled,
        modifier = modifier.onActivate(enabled) {
            val name = draft.value.trim()
            if (name.isNotEmpty()) {
                onSave(name)
                close()
            }
        },
    )
}
```

In the [waypoint editor](screens-and-state.md#declare-and-open-a-screen), this helper can replace the **Save** button with `saveButton(draft, onSave)`.
Keep the **Cancel** button and remove the unused local `canSave`.
The caller's `modifier` reaches one component boundary and the helper appends its own behavior there.
The action receives the delivering [`UiSession`](screens-and-state.md#switch-presentation-and-close), so `close()` affects the screen the player used.

| Symptom | Check |
| --- | --- |
| A disabled button still runs its action | Supply the same flag to `Button` and `onActivate`. A separate press handler can still consume input. |
| A button looks highlighted but does nothing | Hover and focus can both highlight an enabled Minecraft button. Verify that the returned modifier chain reaches the button. |
| A click works but Enter does nothing | Check [which control has focus](#keyboard-focus-and-text-input) and use `onActivate` for the shared action. A simple `onPress` handles only the primary pointer button. |
| A tap inside a list seems delayed | A [draggable viewport](scrolling.md#keep-controls-usable-inside-a-scroller) can defer activation until release to distinguish a tap from scrolling. |

`onActivate(false)` returns the original chain without retaining the action or adding a focus target.
Other modifiers on the chain can still accept focus.
For a [source-backed enabled value](screens-and-state.md#observe-changing-regions), pass the same `StateSource<Boolean>` to both calls.
The source overload retains the action and checks the committed flag at input time.
Repeated key presses can activate again, so protect operations that must run only once.

## Typed component actions

Listen for the value the control has accepted.
For example, a waypoint picker should update its caption when the selection changes.
Call `waypointPicker().open()` on the Minecraft client thread and click **Harbor**.
The caption changes to **Selected: Harbor**.
Choosing the same row again leaves the selection unchanged.

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.SelectionList
import dev.s7a.strata.component.SelectionListState
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onSelectionChange
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition

/** Uses the unique, fixed names as row keys for this small list. */
internal fun waypointPicker(): UiDefinition {
    val names = listOf("Camp", "Harbor", "Mine")
    val selection = SelectionListState<String>()
    val caption = mutableStateOf("Choose a waypoint")
    return UiDefinition("Waypoints") {
        Column(spacing = 4) {
            Text(caption.value)
            SelectionList(
                items = names,
                keyOf = { it },
                state = selection,
                viewportSize = IntSize(160, 60),
                rowHeight = 20,
                modifier = Modifier.onSelectionChange(selection) { key ->
                    caption.value = "Selected: $key"
                },
            ) { name ->
                Text(name)
            }
        }
    }
}
```

The [list implementation](../../api/src/main/kotlin/dev/s7a/strata/component/SelectionListComponents.kt) changes the selected key before delivering the action.
The selection state refreshes the visible rows.
Reading `selection.selectedKey` alone in the outer column would leave the caption stale.
The caption therefore reads its own observable value.

If code also calls `selection.select(key)` or `clearSelection()`, update the caption on a successful change there too.
Those methods return a Boolean and do not dispatch the input action.
For editable or duplicate names, use a stable ID as the row key and look up its current display name.

| Control | Modifier | Value delivered |
| --- | --- | --- |
| `Checkbox` | `onCheckedChange` | New Boolean selection |
| `Slider` | `onSliderChange` | New `Double` value |
| `CycleButton` | `onCycle(choices)` | Option from that `CycleButtonState` |
| `SelectionList` | `onSelectionChange(selection)` | Key from that `SelectionListState` |

Use a state-bound handler when sharing a modifier across controls, forwarding a generic value or distinguishing values with the same runtime representation.
For a concrete runtime type, `onCycle<Int>` and `onSelectionChange<String>` can accept matching values across instances.
A mismatch leaves the action available to an outer handler.
Exceptions from a matching callback propagate.

A type-only handler for `List<String>` cannot verify the erased type argument and installs no handler.
On JavaScript, an integer handler skips fractions, non-finite numbers and values outside its range.
Different Kotlin number types can share one representation.
The [migration examples](../../DEPRECATION.md#erased-cycle-and-selection-handlers) cover recompilation and JVM compatibility.

## Size and padding

Suppose a label needs a colored, clickable margin.
Put both the background and activation outside the padding, as in `Modifier.background(color).onActivate { close() }.padding(4)`.
Move either one after `padding` to limit that behavior to the inner rectangle.

For a parent with zero minimums and enough space, these chains allocate different sizes.

| Chain | Outside | Available to the child |
| --- | --- | --- |
| `Modifier.size(80, 20).padding(4)` | 80 × 20 | 72 × 12 |
| `Modifier.padding(4).size(80, 20)` | 88 × 28 | 80 × 20 |

One way to check the order is to click just inside the outer edge.
The [modifier tests](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/BuiltinModifierIntegrationTest.kt) compare the bounds sent to the child, the background and the semantics output.

- `size`, `width` and `height` request exact non-negative extents within the parent's constraints.
- `sizeIn`, `widthIn` and `heightIn` restrict the available range.
  If the ranges do not overlap, the nearest parent boundary wins.
- `fillMaxSize`, `fillMaxWidth` and `fillMaxHeight` take the full bounded extent and preserve unbounded axes.
- `padding` reduces child constraints, then adds the insets back within the parent and [coordinate limits](../reference/layout.md#coordinate-limits).

## Backgrounds and semantics

Choose the surface that owns the rectangle.
Put `menuBackground()` on a screen-sized layout for the standard menu surface.
Use `background(color)` for a solid panel or `imageBackground` for a stretched, tiled or nine-slice image.
`containerBackground(rows)` also provides the preferred dimensions of a generic container.
The [inventory example](../examples/screens.md#screen-inventory) shows how slots fit that surface.

When composing a control from graphics, give it an accessible name and role through `semantics`.
This emits a separate entry before its descendants.
The [responsive panel](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyResponsivePanel.kt) combines a colored `Spacer`, `onActivate` and `SemanticsRole.Button` so the dismissal action has a name.
For standard buttons, keep the visible label meaningful even when the allocated width clips it.
Use a [tooltip](#tooltips) for extra context that players can skip.

## Keyboard focus and text input

Start with the pointer away from the controls.
Call `openConfirmationScreen` from the [two-button example](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/OpenScreenExample.kt) on the Minecraft client thread and press Enter.
**Stay here** owns initial focus and closes the screen.
Reopen it and use Tab or Shift+Tab to move focus before pressing Space.

- `initialFocus()` requests focus when layout has no retained owner.
  The first placed, accepting request in logical tree order wins.
- `focusable()` adds a target.
  `onFocusChanged` observes transitions and also makes the component focusable.
- A primary press picks the deepest accepting target under the pointer, preferring later-painted siblings.
  Ordinary pointer consumption is a separate decision.
- Tab traverses eligible visible components, visiting parents before their children and wrapping at the ends.
  Shift reverses direction.
  A handler that consumes Tab prevents traversal.
- A clipped owner can retain focus while hidden.
  Removing a row during virtualization clears its focus, even if a row with the same key returns later.

Use `onKeyEvent`, `onKeyPress` and `onKeyRelease` for physical keys.
Focused modifiers run from the innermost outward before the component.
Consuming an editor's key there suppresses its usual handling.
Use `onTextInput`, `onCharacterInput` and `onPreedit` for committed characters and [input method composition](text.md#ime-composition).
Enabled standard editors request native text input automatically.
A custom editor supplies `FocusTargetNode.requiresTextInput` and invalidates presentation when it changes.
A key listener alone cannot request an IME.

## Pointer input and capture

Use ordinary hit testing for isolated presses and capture when a drag has to continue outside the original target.

- Use `onPress`, `onRelease`, `onMove`, `onDrag`, `onScroll` or `onPointerEvent` for ordinary hit testing.
  A typed local callback receives both the event and a position relative to this modifier.
  Return `InputResult.Consumed` to stop dispatch or `Ignored` to let another candidate handle it.
- Use `onHover` for enter and exit notifications.
  Moving or dragging the pointer updates hover without consuming movement.
  A layout change under a stationary pointer waits for another pointer event.
- Use `onCapturedPointerEvent` to keep receiving the drag and release across ancestor clips.

This local modifier tracks the primary button and reports unclamped positions to a drawing surface.
Create the `dragging` state once outside the definition's content.

```kotlin
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onCapturedPointerEvent
import dev.s7a.strata.state.MutableState

/** Reports points during a primary drag and clears the flag on release or cancellation. */
internal fun Modifier.drawStroke(
    dragging: MutableState<Boolean>,
    draw: (IntOffset) -> Unit,
): Modifier = onCapturedPointerEvent(onCancel = { dragging.value = false }) { event, point ->
    when {
        event is PointerEvent.Press && event.button == PointerButton.Primary -> {
            dragging.value = true
            draw(point)
            InputResult.Consumed
        }
        event is PointerEvent.Drag && event.button == PointerButton.Primary && dragging.value -> {
            draw(point)
            InputResult.Consumed
        }
        event is PointerEvent.Release && event.button == PointerButton.Primary && dragging.value -> {
            dragging.value = false
            InputResult.Consumed
        }
        else -> InputResult.Ignored
    }
}
```

Consuming the initial press acquires capture when it is available.
While captured, moves and matching drags and releases go exclusively to that handler.
Other buttons, scrolling and hover keep their normal hit testing.
A matching release clears capture before the callback.
Replacement, removal, unplacement, input reset, detachment, close or failure can instead trigger `onCancel`.
Clear caller-owned gesture state there and avoid accessing closed session resources.
Replacing callbacks at the same retained position preserves capture.
See the [canvas example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyCanvas.kt) and [capture tests](../../runtime/core/src/test/kotlin/dev/s7a/strata/runtime/PointerInputModifierTest.kt).
For a scaled canvas, check [which coordinate system receives input](#fit-a-design-surface).

For a [remote UI](../reference/remote-protocol.md#editing-and-local-behavior), use overloads that declare the immediate result or button filter up front.
The client must decide propagation before a server callback can run.

## Tooltips

Keep essential instructions visible beside the action.
A disabled button can still show a tooltip under the pointer, but `onActivate(false)` gives keyboard users no Tab stop.
Check that the player can [make the decision without hovering](screen-design.md#decide-what-needs-words).

Use `Modifier.tooltip("Saved locally")` or the `UiText` overload for one line.
For a richer preview, `Modifier.tooltip { Column { ... } }` creates one display-only root during declaration.
The content can observe changes while hidden.
It receives no focus or input, even if it contains an interactive control.

The usual delay is 500 milliseconds.
Set `delayMillis = 0` to show the tooltip immediately.
Only the first overlapping target in hit order starts its timer.
Leaving the target, resetting input or detaching clears the timer.
Changing the delay restarts it.

The tooltip appears below the anchor when possible or above it when needed, clipped to the viewport independently of ancestor clips.
It reserves no space in the layout.
`decorated = false` removes the standard surface, frame and three-pixel inset while keeping the four-pixel gap to the anchor.
Use [multiline text](text.md#multiline-display) for a narrow preview and check that remote clients support its component types.

## Fit a design surface

For an illustration authored at 320 by 180 logical pixels, use `Modifier.fillMaxSize().scaleToFit(IntSize(320, 180))`.
The outer modifier takes the viewport.
The inner modifier measures the content at its design size and scales both axes uniformly.
Reversing the calls makes the fill operate inside the design surface.

A 160 by 120 viewport displays that design at 160 by 90 with 15 pixels of space above and below under the default center alignment.
At 640 by 360 it stays 320 by 180 unless you set `allowUpscaling = true`.
An outer axis of zero leaves the child unplaced.

Earlier modifiers see viewport coordinates.
Later modifiers and the child use design coordinates, including for input.
See [fitted artwork](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/FittedArtworkExample.kt) for an image in a fixed-height band, or [responsive panels](layout.md#center-a-responsive-panel) when the layout itself should change.

## Parent-scope modifiers

Call `weight`, child `align` and [map positioning](tiled-images.md#painting-and-overlays) in the scope of the parent that consumes them.
Apply them to its direct child.
When a helper emits a layout, forward the caller's modifier to that outer layout so the parent can [find the weight](layout.md#weight-allocation).

## Updates and extension

Changing a modifier chain keeps the identity of the component and its children.
A size or padding change requests measurement, a background change requests painting and a semantics change updates accessibility information.
Replacing an input callback alone can update behavior without repeating those phases.
Use the [Modifier SPI](../reference/modifier-spi.md) for custom retained nodes and parent data.

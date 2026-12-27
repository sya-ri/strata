# How a screen changes without reopening

Type the first letter of a name in the waypoint editor.
**Save** becomes available.
The cursor stays in the same field even though the Kotlin declaration runs again.

The [waypoint editor's factory](../guides/screens-and-state.md#declare-and-open-a-screen) creates the draft before it returns the `UiDefinition`.
Each time Strata calls the declaration, the callback gets a fresh scope and reads the same `TextFieldState`.
The declaration can supply new labels, flags and actions while the session keeps the compatible editor, including its caret, focus and unfinished composition.

Calling the factory again creates a new draft.
If the caller passed the same draft to two definitions, their sessions would share the committed text but each editor would keep its own caret.

## What makes a declaration run again?

Passing `draft` to the editor lets the editor observe its text.
The rest of the form also depends on that text because the declaration reads `draft.value` in `draft.value.isNotBlank()`.
Changing the committed text can now trigger another evaluation.
Assigning the same text leaves the form alone.

In the [counter exercise](../tutorials/first-interface.md), the label and button states always depend on the count.
A conditional expression depends only on the values it reads on that pass.
The [state tests](../../runtime/core/src/test/kotlin/dev/s7a/strata/runtime/UiSessionObservedStateTest.kt) track the result of `if (branch.value) first.value else second.value` across five frames.

| Before the next frame | Displayed value | Why |
| --- | ---: | --- |
| Start with the branch off, `first = 10`, `second = 20` | 20 | The declaration reads the flag and the second value. |
| Set the first value to 11 and the second to 20 | 20 | The first value has no reader here and the second assignment is equal. |
| Turn the branch on and set the first value to 12, then 13 | 13 | One evaluation sees the latest value and replaces the dependency set. |
| Change the second value to 21 | 13 | The active branch no longer reads the second value. |
| Turn the branch off | 21 | The next evaluation sees the latest second value. |

The writes of 12 and 13 trigger just one evaluation.
Changing an ordinary Kotlin variable or mutating a list in place can go unnoticed altogether.
To update a list of waypoints, assign a new immutable list to `MutableState.value`.

## Two inputs can arrive between frames

The last frame showed `Cam` with **Save** enabled.
The player types `p`, then presses **Save** before the next frame.
The editor has committed `Camp`, but the handler still comes from the frame that showed `Cam`.

If the handler captured a string computed during declaration, it would save `Cam`.
The [example](../guides/screens-and-state.md#declare-and-open-a-screen) reads `draft.value` again inside the handler and gets `Camp`.
The same check prevents saving a now-empty value after a deletion.
Reading a value only inside an event handler does not subscribe the declaration to it.

The session can refresh pending geometry before dispatching another event with the last committed viewport.
Reevaluating content, drawing and publishing a new set of semantics happen at the [frame boundary](../development/ui-sessions.md#frames-and-input).
For a command that must act on exactly what the player reviewed, capture the displayed choice and validate it when the command runs.

## What keeps the same editor in place?

The runtime matches each new child with a retained child under the same parent.
Without a key, a compatible child at the same position can be reused.
That works for a form with a prompt, an editor and a row of actions in stable positions.
After a reorder, the editor at the first position could keep its focus even though it now belongs to a different item.

In the [keyed list demo](https://gh.s7a.dev/strata/demos/keyed-list/), press **Reverse**.
Item 3 now occupies the first position.
The [row declaration](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/KeyedListDemo.kt) puts `ElementKey(item)` on the row itself.
Strata can move the retained row and its children with the item.
The [keyed layout tests](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/KeyedLayoutIntegrationTest.kt) check that the new order paints correctly without detaching the moved nodes.

Keys must be unique among direct siblings.
A new parent, incompatible element type or removal still ends that node's lifetime.
If filtering hides a row by removing it from the declaration, a later row with the same key starts fresh.
Keep edits that should survive filtering in application state indexed by the stable item ID.
The [matching rules](../reference/element-spi.md#keys-and-reconciliation) also explain why changing a modifier can preserve the underlying component.

## What changes when data arrives elsewhere?

A background save task can publish progress through a [state source](../reference/state-sources.md).
The UI queues revisions and takes a consistent set of pending observations for the frame.
An update arriving after that cutoff waits for the next frame.
The [save progress example](../guides/screens-and-state.md#observe-changing-regions) uses one source for a progress message, a button and its activation behavior.
The runtime can share the source subscription and update an observed region while the rest of the declaration stays unchanged.

Two independent sources have separate revision sequences.
If a waypoint's name and coordinates must always describe the same edit, publish them together as one immutable value.

For a server-owned screen, the client can move focus and draw hover feedback immediately.
The server or proxy handles the action and sends the revised declaration back to the client.
The session handle lets the caller control the session.
[Client acknowledgement](../reference/platform-events.md#application-and-terminal-boundaries) confirms that the client applied the change, but the frame may still be waiting to appear on the display.

## When does the state go away?

[Switching between a screen and a HUD](../guides/screens-and-state.md#switch-presentation-and-close) keeps the same session and releases transient input such as focus and pointer capture.
Closing ends the session and releases its observations.
A draft kept by the caller on the same execution owner can outlive the session.
Pass that draft into the next definition to resume editing, or create a fresh one to start with an empty field.

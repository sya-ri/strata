# How a screen changes without reopening

Type the first letter of a name in the [waypoint editor](../guides/screens-and-state.md#declare-and-open-a-screen).
**Save** becomes available.
The cursor stays in the same field even though the Kotlin declaration runs again.

Three things have different lifetimes here.

| Part | What survives an edit? |
| --- | --- |
| The application's `TextFieldState` | The committed text. The factory creates this object once for the opening. |
| The declaration inside `UiDefinition` | The callback can run again and supply new labels, flags and actions. Each invocation has a fresh scope. |
| The open session | The runtime keeps compatible controls, including the editor that owns the caret, focus and unfinished composition. |

Opening a second definition creates a new session.
Calling the factory again creates a new draft because the factory chooses where to construct it.
Passing a caller-owned draft into two definitions would let them share the committed text while each editor kept its own caret.

## What makes a declaration run again?

When Strata evaluates `draft.value.isNotBlank()`, the read records a dependency.
A change to the committed text makes the declaration eligible to run again.
An equal assignment leaves it alone.
Passing `draft` to the editor lets the editor observe its own text, while reading `draft.value` in the surrounding declaration also makes the rest of the form depend on that value.

In the [counter exercise](../tutorials/first-interface.md), a single local value supplies both the label and the enabled flags.
For a conditional expression, only the branch that actually ran contributed reads.
The [state tests](../../runtime/core/src/test/kotlin/dev/s7a/strata/runtime/UiSessionObservedStateTest.kt) make the difference visible with the expression `if (branch.value) first.value else second.value`.

| Before the next frame | Displayed value | Why |
| --- | ---: | --- |
| Start with the branch off, `first = 10`, `second = 20` | 20 | The declaration reads the flag and the second value. |
| Set the first value to 11 and the second to 20 | 20 | The first value has no reader here and the second assignment is equal. |
| Turn the branch on and set the first value to 12, then 13 | 13 | One evaluation sees the latest value and replaces the dependency set. |
| Change the second value to 21 | 13 | The active branch no longer reads the second value. |
| Turn the branch off | 21 | The next evaluation sees the latest second value. |

This explains why counting evaluations gives a poor estimate of the number of input events.
Several writes can lead to one update.
An ordinary variable or a list changed in place can also change without notifying Strata.
For an observable list of waypoints, assign a new immutable list to `MutableState.value` when its contents change.

## Two inputs can arrive between frames

Imagine that the last frame displayed `Cam` and installed an enabled **Save** action.

1. The player types `p`.
   The editor commits `Camp` to its field state.
2. Before another frame runs, the player presses **Save**.
3. The active handler is still the one from the frame that displayed `Cam`.

If that handler captured a string computed during declaration, it would save `Cam`.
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
It can give the wrong item continuity when the order of a list changes.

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
The server or proxy receives the action and decides how application state changes.
The client then applies the updated declaration.
This is why receiving a session handle, receiving [confirmation of native application](../reference/platform-events.md#application-and-terminal-boundaries) and seeing pixels on a display are separate events.

## When does the state go away?

[Switching between a screen and a HUD](../guides/screens-and-state.md#switch-presentation-and-close) keeps the same session and releases transient input such as focus and pointer capture.
Closing ends the session and releases its observations.
The application can still hold its own state on the appropriate execution owner.
Whether the next opening starts with an empty field or a saved draft is a decision in the factory.

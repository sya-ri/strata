# Build a screen that keeps its input

In this waypoint editor, **Save** stays disabled until the player enters a name.
**Cancel** closes the form and discards the draft.
You can [run the form on a Fabric client](#open-on-the-local-client) or try the [counter exercise](../tutorials/first-interface.md) in your browser.

## Declare and open a screen

Add `waypointEditor` to the Kotlin module that opens the screen.
The factory creates a fresh `draft` for each opening.
To let the player resume editing later, [keep the draft with the caller](#own-component-state).

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.ui.UiDefinition

/** Creates a new draft and reports the trimmed name only on confirmation. */
internal fun waypointEditor(onSave: (String) -> Unit): UiDefinition {
    val draft = TextFieldState(maxLength = 24)
    return UiDefinition("Name a waypoint") {
        val canSave = draft.value.isNotBlank()
        Column(
            modifier = Modifier.fillMaxSize().menuBackground(),
            horizontalAlignment = HorizontalAlignment.Center,
            verticalArrangement = Arrangement.Center,
            spacing = 6,
        ) {
            Text("Waypoint name")
            TextField(draft, IntSize(164, 20), modifier = Modifier.initialFocus())
            Row(spacing = 4) {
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
    }
}
```

### Open on the local client

After [installing the Fabric runtime](installation.md#fabric-client-and-server), call `waypointEditor { name -> println(name) }.open()` on the Minecraft client thread.
The Fabric runtime supplies the active resources.
The **Waypoint name** field has focus when the screen opens.

1. Type two spaces.
   **Save** stays disabled.
2. Type `Camp` after the spaces.
   **Save** becomes available.
3. Choose **Save**.
   The client prints `Camp` without the leading spaces and the screen closes.
4. Call the factory again and open the new definition.
   The field starts empty.
   Enter another name and choose **Cancel**.
   The screen closes without printing a second name.

For a background save, keep the `UiSession` returned by `open()`.
Remove the `close()` immediately after `onSave(name)` so the form can [show progress](#observe-changing-regions).
When the save succeeds, call `session.close()` on the Minecraft client thread.
If it fails, keep the draft available for another attempt.

### Handle opening failures

Each definition can open once.
Use `open()` when the presenter and thread are known, or inspect the result of `tryOpen()` when opening is optional.
Both run synchronously on the calling thread.

| Result of `tryOpen()` | What to do |
| --- | --- |
| `UiOpenResult.Opened` | Keep `result.session` if another action needs to control the UI. |
| `RuntimeUnavailable` | Install or wait for the client presenter, then retry the same definition. |
| `WrongOwner` | Retry on the presenter's execution owner. Create any owner-bound state there too. |
| `DefinitionUnavailable` | The definition has closed or transferred. Call the factory again. |

If you abandon an unused definition, call `definition.close()` to release its captures.
Once the presenter takes ownership, it handles cleanup even if opening fails.
Application and presenter exceptions can still propagate from `tryOpen()`.
After opening, use `session.close()`.

### Open on another host

Calling the factory in the host's opening callback gives each player an independent draft on the thread or region that manages their UI.

| Host | Where to create the definition |
| --- | --- |
| [Fabric server](fabric-server.md#definitions-and-ownership) | Inside `Strata.open(ownerMod, player) { ... }` on the server thread. |
| [Paper or Folia](paper.md#open-a-screen) | Inside `Strata.open(ownerPlugin, player) { ... }` on the primary thread or the player's region. |
| [Velocity](velocity.md#definitions-and-state-ownership) | Inside the factory queued by `Strata.open(ownerPlugin, player) { ... }` on the proxy UI thread. |
| [Browser](web.md#mount-and-update) | Pass a fresh definition to `mountWeb`. Use `WebUiHost.uiSession` to control the mounted screen. |

Keep player-specific values on that owner.
For example, the [Paper counter](../../examples/paper/src/main/kotlin/dev/s7a/strata/examples/paper/PaperDemoScreens.kt) reads the text field when the player presses the button and updates two labels on the server.
The Fabric client handles typing and drawing.

## Add actions and focus

`Modifier.initialFocus()` lets the player start typing without clicking the field.
`Button(enabled = canSave)` controls the appearance and semantics of **Save**.
`Modifier.onActivate(canSave)` applies the same condition to pointer and keyboard input.
See [activation](modifiers.md#activation) for keyboard behavior and [focus traversal](modifiers.md#keyboard-focus-and-text-input) for Tab order.

`canSave` reads `draft.value` during declaration, so a committed edit can enable or disable the button.
[Two inputs can arrive between frames](../explanation/how-screens-update.md#two-inputs-can-arrive-between-frames).
If the player deletes the name and immediately presses **Save**, the button may still be enabled.
The handler reads the latest text and checks it again before calling `onSave`.

Inside `onActivate`, `this` is the session delivering the event.
That is why `close()` works even before the caller has stored the return value of `open()`.
Wrap an existing parameterless function in `onActivate { handler() }` and qualify any outer receiver you need.

### Adjust the form

The 164-pixel field matches the two 80-pixel buttons and their four-pixel gap.
For narrower layouts, [let the buttons wrap](layout.md#flowrow-wrapping).
The `UiDefinition` title supplies the narration name and defaults to Strata's translated title.
`Text` draws the prompt the player sees.
The default presentation is a screen.
Set `pausesGame = true` to request a pause while the screen is open.

## Own component state

The factory creates `TextFieldState` before the `UiDefinition` block so the draft survives updates to **Save**.
Creating it inside the block can replace the editor's state on the next update.

To resume a draft after closing the form, move `val draft = TextFieldState(maxLength = 24)` to the caller.
Add `draft: TextFieldState` before `onSave` in the factory's parameter list and pass the same object to each new definition on the same UI owner.
Now **Cancel** leaves the text in the caller's draft.
If it should undo edits, restore the value from the start of that opening before calling `close()`.

To preserve edits when a row disappears, store them outside the conditional branch that displays the row.
When rows can move, give each direct child a stable `ElementKey` based on the item ID.

Change state in event handlers.
Declaration, measurement, placement and painting must remain free of state writes.
A `UiScope` is valid only while the declaration runs.

| Value you need | Keep outside the declaration | How to use it |
| --- | --- | --- |
| A flag, count or immutable model | `mutableStateOf(initialValue)` from `dev.s7a.strata.state` | Read `.value` in the declaration. Pass `State<T>` to code that only reads it. |
| An editable field or document | `TextFieldState` or `TextAreaState` | Pass the object to the [editor](text.md). Read `.value` in content when another control depends on committed text. |
| A selected item | `SelectionListState<K>` | Use its stable key for selection and [handle changes](modifiers.md#typed-component-actions) to update other controls. |
| A linked scrollbar | `ScrollState`, or the editor's `TextAreaState.scrollState` | Give the [viewport and bar](scrolling.md#link-a-scrollbar) the same state. |
| A map's center and zoom | `PanZoomState` | Share it with [tiled images](tiled-images.md) and navigation controls. |

If only the save action needs the name, reading `draft.value` inside the handler avoids subscribing the whole form.
Changing an ordinary captured Kotlin variable alone cannot schedule a UI update.
For the effect of conditional reads, equal assignments and row keys, see [how screens update](../explanation/how-screens-update.md).

### If the form stays blank or shows old controls

Even when a condition hides every field, the declaration needs one root.
A `Column` with the condition inside it keeps that root in place.
Check for repeated sibling keys and [invalid component arguments](authoring-checks.md#invalidcomponentargument), such as a zero button width.
For these rejected declarations, the screen keeps the previous valid tree and its actions, or stays empty until the first valid declaration.
Exceptions thrown by your own code follow the host's failure path.

## Observe changing regions

A background save task can publish its busy flag through a [`StateSource`](../reference/state-sources.md).
This smaller screen shows the **Save** button and a progress message.
`saving.map { it.not() }` creates a source that enables the button when the task is idle.
`Observe(saving)` adds the message while the task is running.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Observe
import dev.s7a.strata.component.Text
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.map
import dev.s7a.strata.ui.UiDefinition

/** Shows the publisher's progress while it handles a save request. */
internal fun saveProgress(saving: StateSource<Boolean>, requestSave: () -> Unit): UiDefinition {
    val enabled = saving.map { it.not() }
    return UiDefinition("Save waypoint") {
        Column(spacing = 4) {
            Button("Save", enabled = enabled, modifier = Modifier.onActivate(enabled) { requestSave() })
            Observe(saving) { active ->
                if (active) Text("Saving...")
            }
        }
    }
}
```

While `saving` is true, **Save** is disabled and **Saving...** appears.
The publisher controls that flag, so `requestSave()` should start work promptly and guard against duplicate requests before the next update.

In the full editor, wrap the **Save** button in its own `Observe(saving) { active -> ... }`.
Move `canSave` into that block and set it to `active.not() && draft.value.isNotBlank()`.
This keeps the button disabled for blank names even when the task is idle.

Pass a source directly to a parameter that accepts one, as in `Text(status)`.
The [compiled messaging example](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/ReactiveScreenExample.kt) also binds the label and a list directly to sources.

An `Observe` occupies one child position even when its content is empty.
Put `weight` or `align` on the region itself.
Emit one root, wrapping siblings in a layout, or emit nothing to hide the content.
Zero or multiple roots produce an empty region whose natural size is zero, subject to its parent's constraints.
A parent can still reserve space for it through spacing or an exact allocation.

Reuse the source and its projections across updates.
A literal copied from a snapshot will never receive later values.
An `Observe` callback can read local state and observe up to 22 sources in argument order.
Group fields that must agree in one immutable snapshot because independent sources can advance separately.

## Switch presentation and close

For an editor that can stay on screen while the player walks, give a button `Modifier.onActivate { switch(UiPresentation.Hud) }`.
The session keeps its tree, text and scrolling state.
The switch releases keyboard focus, pointer capture and forwarded gameplay keys.
Switching the current screen to a HUD returns to gameplay and leaves unrelated native screens alone.

A HUD starts passive.
Provide a game binding that calls `session.switch(UiPresentation.Screen)` to resume editing, or [enable the cursor](#control-game-input) before expecting a HUD button to work.
The [compiled HUD](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyHud.kt) demonstrates both presentations with one counter.

Control requests inside a handler take effect after event delivery.
An immediate `UiOperationResult.Rejected` includes the reason.
For example, `UiRejection.Capacity` leaves any earlier accepted request in place.
After acceptance, inspect `session.status` for opening, a pending switch, `Ready.rejection` or a terminal `Closed.reason`.
Repeated close is safe and takes precedence over pending switches.

`session.presentation` is initially null and keeps the last applied presentation after close.
For remote sessions, wait for [client acknowledgement](../reference/platform-events.md#application-and-terminal-boundaries) before treating a screen as installed.
A failing host callback on an already presented local Fabric UI can end that session with `UiCloseReason.Failed`.
The adapter logs the error after cleanup and can continue drawing unrelated HUDs.

## Categorize screens and place HUDs

Set `presentation = UiPresentation.Hud` on the definition for an overlay that follows the player's screen.
To keep an existing editor's draft while returning to gameplay, [switch its presentation](#switch-presentation-and-close).
Set `visibility = UiVisibilityPolicy(screens = mapOf(UiScreenKind.Chat to UiVisibility.KeepVisible))` to keep it visible while chat is open.

To target one screen, assign it a category such as `UiCategory(ResourceId("example", "map"))` and add that category to the HUD's `categories` rules.
Strata checks the category first, then the screen kind (`Strata`, `Inventory`, `Chat`, `Pause` or `Other`), then the default rule.
With no ordinary screen, the HUD remains visible.

| Policy | Effect while another screen is open |
| --- | --- |
| `KeepVisible` | Continue drawing behind the screen. |
| `Hide` (default) | Retain state and remote updates, stop drawing and end interaction. Closing the screen restores visibility. |
| `Close` | End the session. Create a new definition to show the HUD again. |

Minecraft draws these HUDs above the vanilla HUD and below ordinary screens, in ascending `hudOrder` and then opening order.
They follow F1 visibility.
An overlay with a bound [inventory slot](#connect-minecraft-resources) also depends on that container's lifetime.

## Control game input

A passive HUD leaves gameplay alone.
To use a pointer, call `session.setInteractionMode(UiInteractionMode.Cursor)` when no ordinary screen is open.
Strata supplies no default activation key.
Escape or `UiInteractionMode.None` ends interaction, as does selecting another HUD.
Use `UiInteractionMode.Look` for camera control when the input policy permits looking.

While the UI owns input, the default `UiInputPolicy.BlockAll` blocks gameplay.
Call `session.setInputPolicy(UiInputPolicy.Movement)` for movement, jumping, sneaking and sprinting.
Use individual permissions for look, attack, use, hotbar, drop, swap hands and pick, or `UiInputPolicy.All` for all supported actions.
Consumed UI input stays with the UI, and text editing suspends all forwarding.

Fabric can adopt permitted movement bindings held when entering from gameplay without replaying presses.
Losing focus, editing text, changing permissions or input owner, switching and closing release held inputs.
The browser host supports screen presentation only and rejects HUD and game-input requests.

## Place a UI in the world

Use a [world display](world-displays.md) for a sign at a fixed point or a label that moves with an entity.
The Fabric client returns a separate `WorldDisplay` handle that controls its position, style and lifetime.

### Interact with a world panel

World displays start in display-only mode.
[Set a positive interaction range](world-displays.md#interact-with-a-world-panel) when opening the panel to enable crosshair input.

## Connect Minecraft resources

The [compiled inventory example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyScreenDefinition.kt) combines a resource image, a player head and synchronized slots.

- Use `ImageSource.Resource(ResourceId("example", "textures/gui/status.png"))` for a pack image.
  A source rectangle and destination size can differ.
  For names from a configuration file, `ResourceId.createOrNull` checks syntax.
  Check separately that the asset exists.
  Create a new host to pick up replacement pixels after an image has resolved.
- Use `PlayerHead` for a detached skin snapshot with an optional hat layer.
- Use `Slot(bind = Slots.playerInventory(index))` for the player's inventory, `Slots.container(index)` for a logical container slot or `Slots.activeMenu(index)` for a raw menu index.

Bound slots delegate transactions to the active server menu.
An unavailable player, missing index or ambiguous match leaves a slot empty and inactive until Fabric can resolve it on refresh.
A different menu generation closes the affected UI before it can transact with the replacement.
The active Minecraft screen supplies the native item tooltip for a populated bound slot, subject to the carried-item policy.
`highlightable` controls the highlight independently.
For unbound slots, provide your own [tooltip](modifiers.md#tooltips).
Portable hosts can render ordinary slot children without native items.
See the [synchronized inventory](../examples/screens.md#screen-inventory) for a complete arrangement.

## Compatibility entry points

For older code, follow the migration examples for [client](../../DEPRECATION.md#client-ui-entry-points), [Paper](../../DEPRECATION.md#paper-ui-entry-points) or [Velocity](../../DEPRECATION.md#velocity-ui-entry-points) entry points.
Recompile after changing handler types.

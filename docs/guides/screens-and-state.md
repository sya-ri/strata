# Build a screen that keeps its input

Create a waypoint editor with a focused text field, a **Save** button that requires a name and a **Cancel** button that discards the draft.
[Run the form on a Fabric client](#open-on-the-local-client) or start with the simpler [counter exercise](../tutorials/first-interface.md) in your browser.

## Declare and open a screen

Create the draft once per editing session, or [keep it with the caller](#own-component-state) if the player should be able to resume it later.
Read its value inside `UiDefinition` so Strata can update the controls when the player edits it.
Put the three parts of the form inside one root `Column`.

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

The two reads of `draft.value` serve different purposes.
The first supplies the enabled flag when Strata evaluates the screen.
The second gets the latest committed name at the moment of activation.
[Consecutive input events can arrive between frames](../explanation/how-screens-update.md#two-inputs-can-arrive-between-frames), so a previously enabled button still checks that the name is usable.

The 164-pixel field matches the two 80-pixel buttons and their four-pixel gap.
For narrower layouts, [let the buttons wrap](layout.md#flowrow-wrapping).
The constructor title supplies the narration name.
The visible prompt comes from `Text`.
Omit the title to use Strata's translated default.
The default presentation is a screen.
Set `pausesGame = true` to request pausing during screen presentation.

### Open on the local client

After [installing the Fabric runtime](installation.md#fabric-client-and-server), try `waypointEditor { name -> println(name) }.open()` on the Minecraft client thread.
The runtime supplies the active resources and returns a `UiSession` for the open interface.

1. Leave the field blank or enter spaces.
   **Save** stays disabled.
2. Type `Camp`.
   **Save** becomes available and the text field keeps the draft.
3. Choose **Save**.
   The callback receives `Camp` and the screen closes.
4. Call the factory again, enter a different name and choose **Cancel**.
   The callback never runs.

Replace the print call with your own save operation.
For a slow save, [keep the screen open to show progress](#observe-changing-regions).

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

Use the same factory in the opening callback for your host.
This creates an independent draft on the execution owner responsible for that player's UI.

| Host | Where to create the definition |
| --- | --- |
| [Fabric server](fabric-server.md#definitions-and-ownership) | Inside `Strata.open(ownerMod, player) { ... }` on the server thread. |
| [Paper or Folia](paper.md#open-a-screen) | Inside `Strata.open(ownerPlugin, player) { ... }` on the primary thread or the player's region. |
| [Velocity](velocity.md#definitions-and-state-ownership) | Inside the factory queued by `Strata.open(ownerPlugin, player) { ... }` on the proxy UI thread. |
| [Browser](web.md#mount-and-update) | Pass a fresh definition to `mountWeb`. Use `WebUiHost.uiSession` to control the mounted screen. |

Keep player-specific values on that owner.
For example, the [Paper counter](../../examples/paper/src/main/kotlin/dev/s7a/strata/examples/paper/PaperDemoScreens.kt) reads the text field when the player presses the button and updates two labels on the server.
The Fabric client handles typing and drawing.

## Own component state

Choose the lifetime of each value before writing the layout.

- To reset on each opening, construct the state in the factory, as with `draft`.
- To restore an unfinished draft on reopening, keep the `TextFieldState` with the caller on the same owner and pass it into each new definition.
- To keep a value after a row or branch disappears, store it outside that branch.
  For reorderable items, give each direct child a stable `ElementKey` based on the item ID.

A declaration can run repeatedly.
Creating the draft inside it can replace the editor's state on the next update.
Keep declaration, measurement, placement and painting free of state writes.
Use an event handler to change state and let Strata evaluate the affected content again.
The callback's `UiScope` is valid only during that invocation.

| Value you need | Keep outside the declaration | How to use it |
| --- | --- | --- |
| A flag, count or immutable model | `mutableStateOf(initialValue)` from `dev.s7a.strata.state` | Read `.value` in the declaration. Pass `State<T>` to code that only reads it. |
| An editable field or document | `TextFieldState` or `TextAreaState` | Pass the object to the [editor](text.md). Read `.value` in content when another control depends on committed text. |
| A selected item | `SelectionListState<K>` | Use its stable key for selection and [handle changes](modifiers.md#typed-component-actions) to update other controls. |
| A linked scrollbar | `ScrollState`, or the editor's `TextAreaState.scrollState` | Give the [viewport and bar](scrolling.md#link-a-scrollbar) the same state. |
| A map's center and zoom | `PanZoomState` | Share it with [tiled images](tiled-images.md) and navigation controls. |

The waypoint editor reads `draft.value` during declaration because the button needs to react to every committed edit.
When only the save action needs the name, reading the value inside that action avoids subscribing the whole form.
Changing an ordinary captured Kotlin variable alone cannot schedule a UI update.
For the effect of conditional reads, equal assignments and row keys, see [how screens update](../explanation/how-screens-update.md).

### If the form stays blank or shows old controls

Keep one root even when a condition hides every field.
Use a stable outer `Column` with the condition inside it.
Check for repeated sibling keys and [invalid component arguments](authoring-checks.md#invalidcomponentargument), such as a zero button width.
For these rejected declarations, the screen keeps the previous valid tree and its actions, or stays empty until the first valid declaration.
Exceptions thrown by your own code follow the host's failure path.

## Observe changing regions

Use a [`StateSource`](../reference/state-sources.md) when another owner publishes data.
For example, a background task can publish whether a save is in progress.
Choose the narrowest place that needs the value.

1. For an existing source-backed parameter, pass the source directly, as in `Text(status)`.
2. For a derived value, create a reusable projection such as `val enabled = saving.map { it.not() }` before returning the definition.
3. For a change to the set of children, put the conditional content in `Observe`.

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

Here the publisher controls the busy flag.
The handler should start the operation promptly and guard against duplicate requests while the next update is pending.
The screen stays open to show progress.
The [compiled messaging example](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/ReactiveScreenExample.kt) also binds the label and a list directly to sources.

An `Observe` occupies one child position even when its content is empty.
Put `weight` or `align` on the region itself.
Emit one root, wrapping siblings in a layout, or emit nothing to hide the content.
Zero or multiple roots produce an empty region whose natural size is zero, subject to its parent's constraints.
A parent can still reserve space for it through spacing or an exact allocation.

Keep the source and its projections stable.
Reading a single snapshot into a literal loses future updates.
An `Observe` callback can read local state and observe up to 22 sources in argument order.
Group fields that must agree in one immutable snapshot because independent sources can advance separately.

## Add actions and focus

The waypoint form gives initial focus to the input field.
`Button(enabled = canSave)` controls the appearance and semantics of **Save**.
`Modifier.onActivate(canSave)` controls pointer and keyboard activation.
Supply the same flag to both.
See [activation](modifiers.md#activation) for keyboard behavior and [focus traversal](modifiers.md#keyboard-focus-and-text-input) for Tab order.

Inside `onActivate`, `this` is the session delivering the event.
That is why `close()` works even before the caller has stored the return value of `open()`.
Wrap an existing parameterless function in `onActivate { handler() }` and qualify any outer receiver you need.

## Switch presentation and close

For an editor that can stay on screen while the player walks, give a button `Modifier.onActivate { switch(UiPresentation.Hud) }`.
The session keeps its tree, text and scrolling state.
Switching releases keyboard focus, pointer capture and forwarded gameplay keys.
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

For a particular screen, assign a category such as `UiCategory(ResourceId("example", "map"))` and use that category in the HUD's `categories` rules.
A category match wins over the screen kind (`Strata`, `Inventory`, `Chat`, `Pause` or `Other`), followed by the default rule.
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

# Screens and state

Declare a component tree with `UiDefinition`, keep its state in the application, and open it within the installed runtime's execution owner.
Start with the [compiled README example](../../README.md#api-only-open-example).

## Declare and open a screen

A definition retains its optional narration title, presentation, category, input policy, HUD visibility rules, pause policy, and content callback until opened.
Omitting `title` uses Strata's translatable generic narration name; it never adds a visible title element.
`presentation` defaults to `UiPresentation.Screen`, and `pausesGame` defaults to `false` and applies only to Screen presentation.
The callback emits exactly one root, usually a layout container.
If a changing declaration emits an invalid number of roots, repeats a sibling key or rejects a [built-in argument](authoring-checks.md#invalidcomponentargument), the screen keeps its last admitted tree and actions.
Before the first valid declaration, the screen is empty.
These checks happen before updating retained nodes.
The runtime supplies the active resource profile; application code needs no Minecraft context or separate root builder.

Create a new definition for each opening.
The local `open()` is synchronous and does not switch threads.
If the runtime is missing or rejects the calling thread, the caller may retry or close the definition.
Use `tryOpen()` for a typed local admission result.
`UiOpenResult.RuntimeUnavailable` and `WrongOwner` permit a retry on the presenter's installation owner.
`DefinitionUnavailable` means another attempt or a close has consumed this definition.
`Opened.session` carries the same lifecycle and controls as the result of `open()`.
Once ownership transfers, the runtime handles cleanup, including opening failures.
Exceptions from platform and application callbacks during opening still propagate.
Closing an untransferred definition releases its captures; after opening, call the returned `UiSession.close()` to end the UI.
Paper uses the same definition and handle through the `paper-api` extension `definition.open(plugin, player)`; the plugin owns cleanup on disable.
Do not retain the callback's `UiScope` beyond that invocation.
On Folia, use `Strata.open` to create state inside the player's owner, and `Strata.execute` for later external state or session access from that player's region.
Use the host-specific opening boundary for [Paper and Folia](paper.md), [Velocity](velocity.md), or the [browser runtime](../../README.md#build-a-web-screen-from-source).

## Place a UI in the world

In the Fabric client module, add the same `maven.modrinth:strata-ui` coordinate from the [installation example](../../README.md#fabric-client-and-server) to `compileOnly` on unobfuscated targets or `modCompileOnly` on remapped targets.
The world overloads live in the matching Fabric runtime. Reusable UI declarations can still compile against `strata-api` alone.
With a loaded level, import the Fabric `open` extension and pass the initial position or entity when opening a `UiDefinition`.
The anchor locates the center of the viewport in blocks.
For example, this sign is two blocks wide and half a block tall, regardless of GUI scale.

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3

internal fun sign(): WorldDisplay {
    val ui = UiDefinition { Column { Text("Platform 2") } }
    return ui.open(
        position = Vec3(10.5, 65.0, -3.5),
        viewport = IntSize(80, 20),
        style = WorldDisplayStyle(yaw = Angle.Fixed(180f)),
    )
}

internal fun label(target: Entity): WorldDisplay {
    val ui = UiDefinition { Column { Text("Follow me") } }
    return ui.open(
        entity = target,
        viewport = IntSize(80, 20),
        offset = Vec3(0.0, 2.5, 0.0),
        style = WorldDisplayStyle(yaw = Angle.FollowCamera, seeThrough = true, affectedByLight = false),
    )
}

internal fun attach(panel: WorldDisplay, target: Entity) {
    panel.follow(target, offset = Vec3(0.0, 2.5, 0.0))
}

internal fun park(panel: WorldDisplay) {
    panel.moveTo(Vec3(14.5, 65.0, -3.5), durationTicks = 20)
}

internal fun faceCamera(panel: WorldDisplay) {
    panel.style = panel.style.copy(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera)
}
```

Keep the returned handle to move the same panel without recreating the UI or losing its state.
`moveTo` detaches from any entity and moves the panel in a straight line at constant speed over the specified number of client ticks.
The example takes about one second at normal speed and stops advancing while the game is paused.
Omit `durationTicks` or pass zero to move immediately.
A negative duration is rejected without interrupting the current move.
Calling `moveTo` again during a move starts from the current interpolated position.
Calling `follow` cancels the move and attaches the panel to the supplied entity and offset.
Both operations preserve the viewport and style.

Read or replace `panel.style` on the Minecraft client thread while the panel is open.
Use `copy` to change selected settings or assign a new `WorldDisplayStyle` to replace them all.
The next world frame uses the new style without resetting UI state, changing the anchor or interrupting a move.

Pass the actual client entity to `follow`.
The panel uses the same interpolation as the rendered entity and adds the offset along world axes.
When following the player, it uses the camera clock in first person and the visible player model's clock in third person.
Turning the entity leaves the offset unchanged.
Use `blocksPerPixel` to change the default scale of 0.025 blocks per logical pixel.
World panels use linear filtering to reduce shimmer along glyphs and borders during motion.
Each logical pixel occupies one texel, with a one-texel transparent border around the texture.
The visible size and anchor stay unchanged.
A full upload uses `4 × (width + 2) × (height + 2)` bytes of RGBA data.
The padded width and height must fit the graphics device's texture limit. An oversized viewport is rejected before it consumes the definition.
Motion alone reuses the uploaded texture.
Strata skips frame preparation and uploads for back-facing panels and panels entirely outside the camera view unless they retain keyboard focus or a drag.
Anchor interpolation continues while hidden. The next visible frame applies pending content changes.
When a logical pixel grows beyond roughly four screen pixels, the renderer narrows the blend across each edge to keep close-up text and borders sharp.
The transition is continuous and uses the same texture at all distances.
Detailed images with more than 1,024 horizontal color changes across distinct consecutive rows retain ordinary linear filtering to bound the amount of geometry.

Set `yaw` and `pitch` independently, whether the center is stationary, moving or attached to an entity.
Both default to `Angle.Fixed(0f)`.
Use `panel.style = panel.style.copy(pitch = Angle.FollowCamera)` to change the tilt without changing the horizontal orientation.

| Orientation | `yaw` | `pitch` |
| --- | --- | --- |
| South-facing and level (default) | `Angle.Fixed()` | `Angle.Fixed()` |
| Turn horizontally and hold a downward tilt | `Angle.FollowCamera` | `Angle.Fixed(15f)` |
| Face north and follow the camera vertically | `Angle.Fixed(180f)` | `Angle.FollowCamera` |
| Face the camera on both axes | `Angle.FollowCamera` | `Angle.FollowCamera` |

Fixed angles use Minecraft degrees. Zero yaw faces south and positive pitch tips the face downward.
Only the front face is visible and interactive. For a fixed panel, point that face toward the player.
By default terrain occludes the panel and the center samples block and sky light.
With `seeThrough = true`, panels draw over terrain and clouds. Transparent areas still show the world behind them.
Within each pass panels draw back to front by center depth, with newer panels on top at equal depth.
The native see-through shader bypasses the lightmap, so Strata applies local brightness as a grayscale tint.
Set `affectedByLight = false` for full brightness in either mode.

Panels display rasterizable content such as text, layouts, images and reactive values.
Native inventory item drawing and GPU canvases are unsupported.
Open, move and close panels on the Minecraft client thread.
Retain the returned handle and call `close()` to remove a panel early.
Leaving the level or removing the tracked entity ends its lifetime automatically.

### Interact with a world panel

Set `interactionRange` on either world `open` overload to enable crosshair input within that distance in blocks from the camera.
Omitting it or passing zero keeps the panel display-only.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.world.phys.Vec3

internal fun dismissButton(position: Vec3): WorldDisplay {
    val ui = UiDefinition {
        Button("Dismiss", width = 80, modifier = Modifier.onActivate { close() })
    }
    return ui.open(
        position = position,
        viewport = IntSize(80, 20),
        style = WorldDisplayStyle(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera),
        interactionRange = 6.0,
    )
}
```

Aim at an interactive panel to hover.
See-through panels take priority over ordinary panels, matching their overlay pass.
For ordinary panels the nearest intersection wins.
For overlapping see-through panels the last one drawn wins, even where tilted panels cross.
The hit follows the rendered crosshair even when walking and camera effects shift the view.
Panels clipped at the camera's near or far plane cannot take a click from a visible panel.
The viewport is rectangular, including transparent pixels, and the most recently opened panel wins ties.
Terrain blocks the ray unless `seeThrough` is enabled.
Only the nearest ordinary hit needs a terrain check, even when multiple interactive panels overlap.
An unhandled press or scroll continues to gameplay.
A release-only listener still receives the release while targeted. It cannot suppress a gameplay press that already started.
A handled press keeps the matching drag and release on that panel as the camera or panel moves.
Click a text field to edit it and press Escape to clear focus.
Opening a screen or losing window focus cancels interaction. Click again to resume editing after returning to gameplay.
Callbacks can close the panel, but switching a world panel to a screen or HUD and changing the gameplay input policy are unsupported.

## Switch presentation and close

`session.switch(UiPresentation.Hud)` and `session.switch(UiPresentation.Screen)` preserve the session identity, retained content, text, and scroll values.
Switching releases focus, pointer capture, and forwarded game keys.
Switching the current Screen to HUD returns to the game; it does not close an unrelated native screen.
Promoting a HUD captures the usual Screen return target.

Every `onXxx` callback receives its owning `UiSession` as `this`:

```kotlin
UiDefinition(presentation = UiPresentation.Hud) {
    Column {
        Button("Open as screen", modifier = Modifier.onActivate {
            switch(UiPresentation.Screen)
        })
        Button("Close", modifier = Modifier.onActivate { close() })
    }
}.open()
```

The receiver belongs to the node delivering the event, including when one modifier is reused across UIs.
The [compiled HUD example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyHud.kt) combines these callbacks with category rules and retained application state.
Controls requested in an event apply after event handling returns.
`UiRejection.Capacity` means the controller cannot accept another transition in this event or allocate a sequence number.
It leaves any previously accepted request in place.
Repeated close is safe; close supersedes pending switches and a closed handle cannot reopen.
`presentation` is the last applied native presentation, initially `null`, and retains its last value after close.
For remote UIs it changes only after client application acknowledgement; that acknowledgement does not prove pixels were displayed.
`status` reports opening, ready, a pending switch, or a typed terminal reason.
After Fabric acknowledges a local presentation, a failing host callback can terminate that session with `UiCloseReason.Failed`.
The adapter logs the original exception after cleanup and keeps unrelated HUDs active.
An immediate unsupported request returns `UiOperationResult.Rejected`; asynchronous rejection is available through `UiSessionStatus.Ready.rejection`.

## Categorize screens and place HUDs

`UiCategory(ResourceId("example", "map"))` defines an optional category without registration.
A HUD's `UiVisibilityPolicy` chooses `KeepVisible`, `Hide`, or `Close` for another native screen.
Category overrides take precedence over `UiScreenKind` overrides, followed by the default rule.
Screen kinds are `Strata`, `Inventory`, `Chat`, `Pause`, and `Other`; the default action is `Hide`.
No ordinary screen means the HUD is visible, and its own switch or internal interaction screen is excluded.
Rules apply on opening, switching, and subsequent native screen transitions.

`Hide` retains content and remote updates while stopping rendering and input; closing the other screen restores visibility without restarting HUD interaction.
`Close` terminates ownership and never restores that session automatically.
HUDs render above vanilla HUD elements and below ordinary screens, ordered by ascending `hudOrder` then opening order, and follow F1 visibility.
A HUD containing native Slots is bound to the container generation those Slots first use; replacing that container closes that HUD while independent HUDs remain open.

## Control game input

Passive HUDs leave ordinary gameplay alone.
`setInteractionMode(UiInteractionMode.Cursor)` selects one HUD for interaction; selecting another ends the previous interaction.
Escape or `setInteractionMode(UiInteractionMode.None)` ends HUD interaction.
Starting HUD interaction while an ordinary screen is open is rejected.
There is no built-in activation keybinding.
`UiInteractionMode.Look` captures the mouse for camera control, subject to the input policy.

`UiInputPolicy.BlockAll` is the initial policy; `Movement` enables movement, jumping, sneaking, and sprinting, while `All` enables every supported game action.
Individual settings also control look, attack, use, hotbar selection, drop, swap hands, and pick.
`session.setInputPolicy(...)` changes them while open.
The adapter uses actual native key assignments and ordinary gameplay handling.
When a Fabric screen or interactive HUD acquires input from gameplay, permitted movement bindings already held remain down without replaying presses.
Consumed UI input is not forwarded a second time; text editing suspends all forwarding.
Focus loss, permission changes, input-owner changes, switching, and closing release held inputs.

The Web runtime accepts Screen presentation and explicitly rejects HUD and game input controls.
Its mounted host exposes the same handle through `WebUiHost.uiSession`.

## Compatibility entry points

Prefer `UiDefinition.open()` over `ScreenDefinition`, `Screens.open(...)`, `PaperScreens.open(...)`, and `VelocityScreens.open(...)`.
The older entry points delegate to the common UI path.
Rebuild consuming Mods and plugins after migrating callback types: a stored `() -> Unit` or bound method reference may need a receiver lambda such as `onActivate { handler() }`.
Use the callback's `this` for session operations and qualify an outer receiver explicitly when needed.
Keep event arguments and return values unchanged; synchronous remote input results still require a client implementation.

## Own component state

Create editing and navigation states inside the host's execution owner and keep them outside callbacks that may be reevaluated.
Change application state in event handlers, not during declaration, measurement, layout, or painting.
Captured Kotlin variables are not automatically reactive.

Use `mutableStateOf(initialValue)` from `dev.s7a.strata.state` for an application-owned value and `State<T>` for a read-only view.
Create it outside content inside the host's execution owner.
Reads of `.value` during evaluation track dependencies, so ordinary Kotlin `if`, `when`, loops, and called composition functions update when the value changes.
Equal assignments do not invalidate content; changed assignments coalesce until the next evaluation.
Only values read in the active branch remain dependencies, and reads exclusively inside event handlers do not subscribe content.
Use stable keys for reordered children and retain state outside branches when it must survive their removal.
The [compiled shared scenario](../../integration/web/src/commonMain/kotlin/dev/s7a/strata/integration/web/ReactiveScenario.kt) demonstrates conditional content and keyed reordering on Minecraft, Headless, and Web.

Dedicated control values such as `TextFieldState.value` also participate when read in content.
Passing the state object to its editor alone does not make the parent reevaluate on every edit.
For external publishers, use `StateSource` and the queued observation paths below; it is a different contract from owner-confined `State`.

| State | Use |
| --- | --- |
| `MutableState<T>` | Track application-owned values read during declaration evaluation. |
| `TextFieldState`, `TextAreaState` | Keep committed text and editing ownership. |
| `ScrollState` | Link a `ScrollArea` to an independently placed `Scrollbar`. |
| `TextAreaState.scrollState` | Add an external scrollbar to an editor. |
| `PanZoomState` | Share a center and zoom across [tiled-image viewports](tiled-images.md) and observing controls. |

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

Use a separate `ScrollState` for each independent pane.
Views that share a state follow the same logical offset, clamped to each pane's own range.
A linked scrollbar reflects the longest live range, with the first measured pane winning ties.
A short pane stays at its end while a longer pane scrolls farther.
A position requested before the first measurement applies to all panes already attached, regardless of measurement order.
When the last measured pane leaves, the scrollbar becomes inactive and the position is kept for the next attachment.

Configure primary-pointer dragging through the immutable sealed `DragScrollOptions` policy when constructing `ScrollState`.
A scrollable region defers a tap until release.
If scrolling or a layout change puts another target under the initial press, the pending tap or horizontal slider drag is cancelled.
The runtime compares all overlapping input candidates in dispatch order because a foreground observer can let the press through to the row beneath it.
An overlay that listens only for hover, movement or other mouse buttons leaves the primary drag with the underlying list or slider.
The existing `ScrollState()` and `ScrollState(initialOffset)` calls retain their defaults: dragging and inertia enabled, a four-local-pixel drag threshold, and an exponential decay rate of 9 per second.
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

The [compiled application screen](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyScreenDefinition.kt) creates state before returning its definition.
See each state's [API contract](https://gh.s7a.dev/strata/) for attachment and update rules.

## Observe changing regions

Choose the smallest update boundary:

1. Pass a fixed value directly.
2. Pass a `StateSource` directly when the component supports it, such as `Text(source)`.
3. Retain `source.map { ... }` outside reevaluation for a displayed transformation.
4. Use `Observe` for external-source-driven child changes or unsupported layout/style arguments; owner-thread `State.value` reads already track ordinary Kotlin declarations.

Do not read a snapshot into a literal and expect observation, recreate mapped sources inside content, or wrap a whole screen in `Observe` for independent labels.
The [compiled reactive example](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/ReactiveScreenExample.kt) demonstrates these choices.
Direct inputs preserve the component's modifiers and compatible editing/focus/scroll state.

`Observe(source) { value -> ... }` is one layout child whose callback emits zero or one root.
Use an inner Row or Column for multiple children; apply parent weight and alignment to Observe itself.
A callback with zero or multiple roots produces an empty region with zero natural size, subject to its constraints.
Keep editable state outside its callback and never retain the callback scope or mutate sources there.
Typed overloads accept up to 22 sources in declaration order.
Local state reads inside an Observe callback belong to that region, allowing it to refresh without reevaluating a clean root.

The tree shares subscriptions by source identity and commits pending values at frame boundaries.
Publications coalesce, equal values skip source-driven evaluation, and changed parents refresh child callbacks so captures stay current.
Compatible keys retain descendants; removed regions release observation.
Independent sources do not form a transaction: publish one immutable model when fields must change atomically.
See [external sources](../reference/state-sources.md) for subscription rules and [UI sessions](../development/ui-sessions.md#retained-observed-regions) for runtime ordering and cleanup.

## Add actions and focus

Use `onActivate(enabled)` for an action shared by primary pointer presses and focused Enter or Space presses.
Pass the same enabled value to the control and action modifier.
Use `onPress` for pointer-specific behavior; see [modifiers](modifiers.md) for focus and captured gestures.

## Connect Minecraft resources

Use `ResourceId` for resource-pack content without retaining mapped Minecraft objects.
For names received from a configuration file or another service, `ResourceId.createOrNull(namespace, path)` lets you choose a fallback when the identifier is invalid.
A valid identifier does not guarantee that the resource exists.
`Image` can display a complete asset or a source rectangle at an independent destination size.
The first admitted resource-image resolution is fixed for the host lifetime; create a new host to pick up replacement pixels reliably.

`PlayerHead` uses a detached skin snapshot, including the optional hat layer.
Live `Slot` bindings use `Slots.playerInventory`, `Slots.container`, or raw-index `Slots.activeMenu` and delegate transactions to the active server menu.
An unavailable player, missing index or ambiguous menu location leaves the slot empty and inactive.
Fabric retries during refresh, and the slot becomes interactive when a unique target is available.
A changed menu generation retires the affected session before it can transact with the new container.
Hovering a populated bound Slot in the active Minecraft screen displays the complete vanilla item tooltip, including native item-provided content, advanced-tooltip settings and screen-edge positioning.
The native carried-item policy still applies, and `highlightable` controls the Slot highlight independently of its item tooltip.
Unbound Slots have no native item tooltip; use `Modifier.tooltip` for caller-defined text or component content.
Portable hosts can render ordinary Slot child content, but cannot draw native items.
See the [component overview](../reference/components.md) and [inventory example](../examples/screens.md) for compositions.

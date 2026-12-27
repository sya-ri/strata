---
name: strata
description: Design, implement, refactor or review Strata Minecraft screens, menus, HUDs, world panels and previews. Use for layout, visual fit, controls, state, host boundaries and crosshair interaction in Strata UI.
license: MIT
---

# Strata

## Consumer scope

This skill covers screens in a Mod, plugin or preview. Check the Strata version and public signatures used by the project.
Use public APIs for screen definitions and leave runtime internals to Strata.
Write UI definitions against `strata-api`. Keep platform services and the code that opens the screen in the host integration.
Share the definition factory between Minecraft, Web and Headless. Each preview supplies its own host and data.

For a screen anchored to coordinates or an entity, use the [Fabric world panel API](references/setup.md#fabric-world-panels).
Keep the handle for movement and style changes.
Set a positive `interactionRange` if players should be able to operate a control with the crosshair.

## Screen design

For a new layout or a visual review, identify what the player just did, what they need to read and which action should follow.
Match the [surrounding game screen](references/screen-design.md) and active resource pack.
Keep the requested theme and any artwork that helps the player recognize the task.

- A vanilla workstation or shop usually needs a compact [inventory-style panel](references/inventory-style.md), dark `TextStyle.ContainerLabel` text and standard controls. Leave the world visible around it unless the brief calls for dimming. Use familiar menu spacing for a pause screen and a small local backing for a HUD.
- Check what the host already paints before adding a background. Compare large fills and inset panels with the brief or a named reference. On a plain workstation, keep labels on the neutral face and reserve strong colors for the art, items or a change in state.
- Lay out the real text at the smallest supported size. A 16-row glyph drawn in 8 logical units at 0.75 physical pixels per unit has only 6 output rows. Strokes can disappear even if the label fits. Try reflow or more space first. Have a fresh reader transcribe unfamiliar values without seeing the source, then repeat at ordinary size.
- Keep a price beside the item and a shortage beside the blocked action. With the pointer away, check the cause, next step and visible keyboard focus. Verify keyboard activation separately. Keep consequences, pending work and outcomes visible when the control alone cannot convey them.
- During updates, keep controls in place and check whether a temporary overlay hides the last row or blocks scrolling. Remove redundant labels and frames only after checking that the remaining artwork, names and units still support the same choice. Reserve hover for optional detail.

## Choose components and modifiers

For children on one line use `Row`, for a vertical list use `Column` and for wrapping use `FlowRow`.
`Grid` aligns repeated cells. `Stack` layers controls in the same space.
Before adding a layout with one child, check whether a modifier or the existing parent's alignment already does the job.

- Set gaps and alignment on the parent. Padding creates a local inset. Apply `weight` and `align` only to direct children of the scope that consumes them.
- Modifier operations return immutable chains. Pass, assign or return the result. Check how the order affects paint, clipping and hit areas.
- Paint a container with a background modifier. Use `Image` for a separate child. For icons and illustrations, [check the shapes, joins and gaps](references/artwork.md) at the smallest and widest actual sizes.
- Put actions on modifiers and provide focus, keyboard input and semantics alongside pointer behavior. Start with standard controls and their state and appearance APIs. Keep a custom composition when the theme or input contract requires it.
- Default `Text` fills its exact allocation and clips single-line overflow. `TextLayout.Multiline()` supports hard breaks, wrapping and ellipsis.

Choose a list from the maximum item count and row size.
A scroll container still builds off-screen children.
For large lists use `VirtualList` and stable keys.
Omitting `viewportSize` fills bounded axes locally. An unbounded height or a declaration-only host defaults to one row.
Supply a preferred viewport for a larger remote window and test both size limits.

Check the selected profile's geometry limits before sizing controls from a resizable screen.
Look up the relevant signatures in [components](references/components.md) or [modifiers and layout](references/modifiers-and-layout.md).

## Compose reusable components

Extract a component when several callers share a behavior or layout.
A frame that supplies a border and slots can accept `UiScope.() -> Unit` or a narrower scoped lambda for the variable content.
The router chooses the application. Each application handles its own loading, empty, error and ready states.
Keep the application client, service calls, platform opening code and page selection out of the frame.

A component with a modifiable root should accept `modifier: Modifier = Modifier`.
Apply the caller's chain once to that root, in order. Give children separate internal modifiers.
Pass a stable root key if the component needs to survive reconciliation.

A `UiDefinition` emits exactly one root. `Observe` emits zero or one.
For several siblings, choose a layout that positions them and emit them inside its content.

Ordinary compositions need no registration or new module.
Move a component into a shared module when another consumer needs it.
The [custom component examples](references/custom-components.md) show how to reuse a frame.
Reach for the `Element` and `Node` SPI only when composition cannot express the required measurement, drawing, input, semantics or lifecycle.
For an editor with a different look, try its appearance settings first.

## Preserve state and update boundaries

Keep submitted values and business updates with the screen owner.
Editing, selection, cursor, focus and scrolling state can live closer to the control that needs them.
Pass children the relevant values, retained state and typed events.
Split state holders when their duties or lifetimes differ.

- Create `mutableStateOf`, editor, selection and navigation state outside reevaluated content. Track branches and loops by reading `.value` during evaluation. Passing an editor state object alone leaves its parent unsubscribed to individual edits.
- Pass a supported external `StateSource` directly. A snapshot literal will go stale. Create `source.map { ... }` projections once outside reevaluation.
- For external changes to structure, layout or style, wrap only the affected region in `Observe`. Keep writes, resource fetching and I/O outside declarative evaluation.
- Prefer managed source bindings. Acquire manual subscriptions outside reevaluation and close them when their owner expires.
- Bind a control and its activation to the same retained condition. Recheck eligibility at the authoritative action, especially for a purchase. Opening a new subscription inside the click handler cannot make the transaction atomic.

Keep keys, the session, input state and scroll anchors stable during updates.
Update the existing screen in place.
Retain reusable images and appearance objects. Before caching, identify the owner, key, invalidation rule, size bound and release path.
A cached callback can still incur native composition work.
See the [state and scrolling examples](references/patterns.md) for details.

## Review the resulting tree

Render the screen in context at the smallest and largest supported sizes.
Compare the outline, edges, contrast and control states with the reference.
Try the longest real labels, a live update and both keyboard and pointer input.
Fix the largest discrepancy and render again.

After a refactor, inspect the component tree to check that the router still selects the application, the frame receives its slots and the caller's modifier reaches the intended root.
Compare input, semantics, focus, scroll position and clipping at the original viewport and density, including fractional scaling.
For performance changes, measure idle reuse and update costs separately with the shared Performance testkit.
Exclude asset preparation and screenshots from timing.
Report any missing assets, preview controls, native features or rendering checks.

The [Detekt rules](https://github.com/sya-ri/strata/blob/master/docs/guides/authoring-checks.md) catch specific syntax and resolved symbols.
Review actual uses to judge responsibility, reuse and component choice.
Follow [JVM setup](references/setup.md#detekt-authoring-checks) for dependencies, configuration and the compatible Detekt version.
Run the type-aware task for the changed source set, such as `detektMain`. An untyped run skips these rules.

## Read only for the current task

| Task | Reference |
| --- | --- |
| Dependencies, Fabric/Paper/Velocity opening, Web or Headless setup | [setup](references/setup.md) |
| World position, entity offsets, interpolation, fixed or camera-facing yaw and pitch, crosshair input | [Fabric world panels](references/setup.md#fabric-world-panels) |
| Detekt authoring-rule installation and type-aware verification | [setup](references/setup.md#detekt-authoring-checks) |
| Component choice and exact overload | [components](references/components.md) |
| Modifier order, parent scopes, state/binding signatures | [modifiers and layout](references/modifiers-and-layout.md) |
| Reactive screens, lists, resources, custom editor appearance | [patterns](references/patterns.md) |
| Reusable content slots or a custom retained primitive | [custom components](references/custom-components.md) |
| A primitive with its own measurement, drawing, input, or lifecycle | [retained components](references/retained-components.md) |
| Remote custom projections, codecs, capabilities, input ownership | [remote extensions](references/remote-extensions.md) |
| Visual direction, hierarchy and review of a screen or HUD | [screen design](references/screen-design.md) |
| Icon silhouettes, artwork proportions, image fitting and small-size review | [artwork](references/artwork.md) |
| Vanilla windows, workstations and recessed surfaces | [inventory styling](references/inventory-style.md) |

Host-specific synchronous input and native drawing require the relevant installed implementation.
Keep state access on the host's UI owner thread and check negotiated capabilities before opening remote screens.
For a proposed Strata built-in, require one focused responsibility, two natural independent use cases, and behavior that existing primitives cannot sufficiently compose; application-specific components may remain downstream.

---
name: strata
description: Design, implement, refactor or review Strata Minecraft screens, menus, HUDs, world panels and previews. Use for layout, visual fit, controls, state, host boundaries and crosshair interaction in Strata UI.
license: MIT
---

# Strata

## Consumer scope

Write UI declarations against `strata-api`; keep host opening, platform services, and preview harnesses at their integration boundaries.
Use the same application definition factory for Minecraft, Web, and Headless.
Check the project's selected Strata version and its public signatures before writing code; do not invent overloads or use runtime implementation APIs in ordinary UI.
For a panel anchored to world coordinates or a moving entity, use the [Fabric world panel opening boundary](references/setup.md#fabric-world-panels).
Keep the returned handle for movement and style changes. Set a positive `interactionRange` for controls the player should operate with the crosshair.

## Choose the screen before the colors

- For a new screen, redesign or visual review, use the [screen design guide](references/screen-design.md). Start with the smallest layout and the real text. Identify what the player should notice first and one detail specific to this task. Keep that detail legible before adding decoration.
- For names, amounts and instructions, test an exact reading at the smallest physical size. Budget for the glyph after every transform. For example, a 16-row bitmap drawn in 8 logical units at 0.75 physical pixels per unit has only 6 output rows. Strokes can disappear even when the label fits. Fit the critical reading into the task first. Test reflow and allocation before adding a control. Have a fresh reader transcribe unfamiliar values before revealing the source. Retest at the ordinary size.
- Reconstruct the moment in play. What did the player just do, what do they already know, and what must they decide now? Pick the closest existing screen or resource-pack treatment. Preserve a requested theme and purposeful artwork.
- For "Minecraft-like" or "vanilla", name a reference family. For an in-world transaction or tool, start with a compact [inventory-style panel](references/inventory-style.md), dark `TextStyle.ContainerLabel` labels and standard controls. Use the menu treatment for menus and keep a HUD local to its readout. A Minecraft host alone does not imply an inventory.
- Decide separately what the host paints, what the window owns and what needs an inset. Leave the world visible outside a window unless the design calls for dimming. Check every large fill, including inner strips, against the brief or a named visual reference. For a vanilla workstation with no other reference, keep text on the neutral face and put subject colors in the art, items or meaningful state cues. A place name alone does not specify a theme.
- Give each fact one clear home. Group related values, align comparisons and keep controls steady. Let familiar controls and state changes speak for themselves. Try moving a cue closer to its subject before adding text. Check a temporary overlay in motion. Can the player bring the covered content into view and still reach the last item? Remove a caption, frame or badge and retry the decision in play. Preserve useful art, names and units.
- Check the blocked state with the pointer away. Make the cause and next step apparent from nearby values or one short message. Keep consequences, pending work and outcomes visible when the controls cannot convey them. Use hover for optional detail. Test focus visibility separately from keyboard activation.

## Choose components and modifiers

- Start with the standard component that owns the required behavior. Use `Row` for horizontal siblings, `Column` for vertical siblings, `FlowRow` for wrapping siblings, `Grid` for repeated cells, and `Stack` for intentional overlap. A `Stack` is not a generic wrapper.
- Express sibling relationships with spacing, arrangement, alignment, and weight. Use padding for local insets, not copied coordinates or sibling positioning. Do not add a one-child layout when the child's modifier or the existing parent's alignment expresses the same result.
- Put a container's paint on its layout with a background modifier; use `Image` for an image that is itself a child. Keep clipping, hit areas, and modifier ordering deliberate.
- For illustrations and icons, [fit the art independently](references/artwork.md). Name the shapes, joins and gaps that must survive. Check them first at the smallest actual size and again at a wider one. Recognizing the subject alone is insufficient.
- Modifier operations return an immutable chain. Pass, assign, or return the result; calling an operation without using its result changes nothing.
- Use parent-data modifiers such as `weight` and `align` only for the direct child of the scope that consumes them. Do not move them into a helper with an unrelated receiver.
- Put actions on modifiers. Prefer standard controls and their state/appearance APIs; retain a custom composition when a theme or input contract needs it. Supply semantics, focus, and keyboard activation as well as pointer behavior.
- Default `Text` fills an exact slot and clips single-line overflow. Use `TextLayout.Multiline()` for wrapping, hard breaks or ellipsis.
- Choose virtualization from the maximum real item count and row geometry. Use stable keys and `VirtualList` for large lists; a scroll container alone does not avoid constructing invisible items.
- Omit `viewportSize` on a local `VirtualList` to fill the bounded axes. An unbounded height or a declaration-only host defaults to one row. Use a preferred viewport for a larger remote window. Test the smallest and largest allocations with the renderer.
- Check the selected profile's geometry limits as well as API signatures before deriving a control's dimensions from a resizable screen.

Read [components](references/components.md) and [modifiers and layout](references/modifiers-and-layout.md) for the exact signatures needed by the change, rather than loading the whole catalog by default.

## Compose reusable components

- Give each reusable component one UI responsibility. Extract repeated structure or behavior with a shared meaning; do not create a wrapper solely to rename a standard call or collect unrelated helpers.
- A shared frame owns its geometry, decoration, and common slots. Receive variable content as `UiScope.() -> Unit` or an appropriate scoped lambda. Keep application selection in the router and each application's UI in that application.
- Do not pass an application/page discriminator or the entire application client into a shared frame so it can implement several applications with branches. Loading, empty, error, and ready branches inside the application that owns those states are valid.
- Let the caller supply a `modifier` with `Modifier` as the default when the component has a modifiable root. Apply it once to that root, preserving order; use separate internal modifiers for children. Do not ignore it or distribute it across several children. Pass stable root keys when identity must survive reconciliation.
- Emit exactly one root in a `UiDefinition` and zero or one root in `Observe`. Use an intentional layout for sibling roots; layout content may emit multiple children.
- Compose public primitives first. Use the `Element`/`Node` SPI only for retained measurement, drawing, input, semantics, or lifecycle behavior that composition cannot express. Do not reimplement standard editing or drawing merely to change its appearance.
- Keep shared UI free of host opening and business-service access. Share a module when multiple consumers need the same component; an ordinary application-local composition needs no registration or new module.

See [custom components](references/custom-components.md) for compiled content-slot examples and the retained SPI boundary.

## Preserve state and update boundaries

- Give state an explicit owner and lifetime. Keep business/data updates and submitted values in the screen owner; keep UI-only editing mechanics, focus, and scrolling near the components that need them. Pass children the necessary values, retained state, and typed events rather than the whole controller. Split a state holder when responsibilities or lifetimes differ, not merely to increase the number of classes.
- Retain application `mutableStateOf`, editing, selection, cursor, scroll, and list-navigation state outside reevaluated content. Read `.value` during evaluation to track ordinary branches and loops; passing an editor state object alone does not subscribe its parent to every edit.
- Pass supported external `StateSource` arguments directly. Retain `source.map { ... }` projections outside reevaluation; do not replace changing sources with nonreactive snapshot literals or recreate projections in callbacks.
- Use a narrow `Observe` for external-source structural changes or unsupported layout/style inputs. Do not observe a whole screen for independent labels. Do not publish state, fetch resources, or perform I/O from declarative evaluation.
- Use managed source bindings for UI observation. Acquire manual subscriptions in their owner outside reevaluation and close their handles at the end of that owner's lifetime.
- When eligibility changes, bind the control and its activation to the same retained condition. Let the action owner validate authoritative state. Opening a throwaway subscription on each click cannot make a transaction atomic.
- Retain reusable images and appearance objects. Describe each cache's owner, key, invalidation, bound, and release path before adding it; caching a callback does not eliminate native composition work.
- Keep keys, the owning session, input state, and scroll anchors stable through data updates. Do not reopen the screen or rebuild the host to refresh content.

Read [patterns](references/patterns.md) when implementing reactive content, scrolling, resources, or editors.

## Review the resulting tree

Inspect the rendered screen at the smallest and largest supported sizes, including its surroundings. Compare the reference's silhouette, edges, label contrast and control states. Check the longest real labels and a live state change with pointer and keyboard input. Fix the largest mismatch and render again. If rendering is unavailable, identify the unverified result.

Check the actual component tree, not just file names: the router selects applications, the frame receives slots, application components own their states, and shared components apply modifiers at the intended boundary.
Compare input, semantics, focus, scroll position, and clipping before and after a refactor at the real viewport and density, including fractional scaling.
Measure affected workloads with the shared Performance testkit, keeping resource preparation and screenshots outside timed work; verify idle reuse and update invalidation separately.
Report missing preview controls, assets, or native capabilities explicitly instead of replacing the UI and claiming parity.

Static checks cover only their documented syntactic or resolved-symbol contracts.
Responsibility boundaries, meaningful reuse, and suitability of a component still require reviewing real examples; do not ban every branch or every custom composition.
See the [authoring checks guide](https://github.com/sya-ri/strata/blob/master/docs/guides/authoring-checks.md) for the optional type-aware Detekt rules and their limits.
When installing these checks in a JVM project, read [setup](references/setup.md#detekt-authoring-checks) for the Maven dependency, configuration, compatible Detekt version, and source-set verification task.
Run the type-aware task for the changed source set, such as `detektMain`; a successful untyped run does not verify these rules.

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

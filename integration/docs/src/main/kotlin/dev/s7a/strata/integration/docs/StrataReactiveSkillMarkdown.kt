package dev.s7a.strata.integration.docs

/**
 * Owns generated reactive authoring guidance; fragments preserve their caller's document whitespace.
 */
internal object StrataReactiveSkillMarkdown {
    /**
     * Renders the exact source and binary extension inventory as a fragment for the modifier reference.
     */
    internal fun extensions(
        signatures: KotlinSourceSignatureInventory.Result,
        stateExtensions: Map<String, List<String>>,
    ): String =
        """### StateSource extensions

Import `dev.s7a.strata.state.map` to derive a read-only source.
Create the projection once outside reevaluation and keep the transformation pure and inexpensive.
A component observes the projection directly and skips equal mapped results.
Ordinary subscriptions still receive each revision and follow the original source's close contract.

```kotlin
${signatures.stateExtensions.values.flatten().joinToString("\n")}
```

Compiled extension fingerprints

```text
${stateExtensions.values.flatten().joinToString("\n")}
```"""

    /**
     * Renders reactive authoring choices and counterexamples around the compiled API-only example.
     */
    internal fun patterns(reactiveExample: String): String =
        """$STATE_OWNERSHIP

## Choose the smallest reactive boundary

For a fixed label, pass a literal.
If the label already comes from a `StateSource`, pass the source directly to the supported argument.
To transform its value, create `source.map { ... }` once outside reevaluated content and pass the projection.

When a source adds, removes or replaces controls, wrap the affected region in `Observe` with one to 22 typed sources.
Retain editor, selection and scrolling state outside the callback.
For long histories, use `VirtualList` with stable keys and retained navigation state.

```kotlin
$reactiveExample
```

This example uses unique history strings as keys.
For real messages, use an immutable ID so two messages can have the same text.
The caller publishes immutable snapshots. Updates reach the open screen without a manual refresh.

Direct source overloads cover text, progress, image and player head sources, slot bindings and highlights, labels, enabled and selected states, cycle label formatting, list items and availability at either end of a list.
A call can mix literal and source arguments. Check the overload for each component.
Editing and selection still need their own mutable state.
For size, color, decoration or layout, read local state during evaluation or compute a literal inside a narrow `Observe`.

For a light or colored editor, use `TextInputAppearance.Custom` with `TextStyle.ContainerLabel`.
Supply normal/focused/disabled nine-slice frames, caret and composition colors, and nonempty image centers after borders.
Custom frames replace the editor frame, including transparent pixels; a background modifier cannot replace it.
Retain images, appearance, and state outside reevaluation; use a narrow Observe for theme changes.
Appearance-only changes repaint without remeasurement or loss of focus/composition/scroll, but may still upload pixels.
Indexed list counts and lookup functions remain one coherent caller-owned indexed API: mutate the backing model and call its existing `refresh()`. Do not split count and lookup into independent sources.
Canvas frame and tiled-image tile delivery retain their dedicated lifetimes; a direct source replaces the source descriptor itself.

$UPDATE_COST

## Rendering cost

Cached foreground callbacks still contribute commands to composition.
A lower-layer change can require rasterizing and uploading an unchanged translucent foreground; geometry changes can also invalidate ancestor overlays.
Strata does not promise per-component damage rectangles or skip fully occluded updates.
Limit full-area translucent layers around frequent updates, or measure their complete composition at the intended resolution and rate.
Use test-owned callback probes, actual texture identity, external timing and final pixels; production runtimes contain no measurement hooks. See [measurement boundaries](https://github.com/sya-ri/strata/blob/master/docs/development/render-monitoring.md).
Diagnostics belong in the runtime test harness, outside application UI source."""

    private const val UPDATE_COST: String =
        """## Avoid unnecessary reevaluation

Default Text requests its natural single-line size and clips overflow inside a smaller allocation.
A fixed-size Observe can reserve a rectangle for a changing label. Use `TextLayout.Multiline()` for wrapping or ellipsis.
Literal and source-backed text share this geometry contract.

| Pattern to avoid | Actual cost or missing behavior | Replacement |
| --- | --- | --- |
| One `Observe(clock, history, sending)` around the whole screen | Every clock change invokes the screen-sized callback and supplies new child definitions; captured child callbacks also change. | `Text(clock)`, direct list items, and retained enabled/label projections. |
| `Text(snapshot.value)` | This is a literal; publishing a later revision does not update it. | `Text(source)` or a retained `source.map { ... }`. |
| Creating `state.map { ... }` inside an `Observe` | A new source identity causes graph admission and initial transformation; changed parent content still refreshes the child declaration. | Create the projection once beside the retained editor/list state. |
| Creating `TextAreaState` or list navigation state inside reevaluation | Replaces editing/scroll ownership and can reset focus, composition, cursor, or the visible anchor. | Retain each dedicated state outside callbacks. |

`Observe` is one layout child and emits zero or one root; put weight and parent alignment on the region.
Direct inputs keep modifiers on the actual component.
Projections share committed source snapshots in a tree; equal results stop downstream work, although changed inputs may still run the mapper.
Ordinary subscriptions retain every revision, including equal mapped values.
Owner-confined state read inside an `Observe` callback belongs to that retained region's dependency set, so it can refresh without reevaluating a clean root.
Mappers and declaration callbacks must not mutate sources or perform I/O; publish one immutable model for atomic field changes.
Changed parent callbacks refresh captures even with stable keys, and real text-width changes still require ancestor measurement."""

    private const val STATE_OWNERSHIP: String =
        """## Choose state ownership first

Use `mutableStateOf(initialValue)` for an application-owned `MutableState<T>` and expose `State<T>` for read-only access.
Import it from `dev.s7a.strata.state`, construct it inside the host's execution owner, and retain it outside the `UiDefinition` callback.
Reading `.value` during evaluation records a dependency, including ordinary Kotlin `if`, `when`, loops, and called composition functions.
Changed assignments schedule reevaluation; equal assignments do not, and multiple writes before the next frame coalesce.
Event-callback-only reads do not subscribe content, and inactive branches stop observing values they no longer read.
Use stable `ElementKey` values for reordered children and retain state that must survive branch removal outside that branch.
The [compiled shared scenario](https://github.com/sya-ri/strata/blob/master/integration/web/src/commonMain/kotlin/dev/s7a/strata/integration/web/ReactiveScenario.kt) exercises these rules across Minecraft, Headless, and Web.

Reading `CheckboxState.checked`, `CycleButtonState.value`, `SliderState.value`, `TextFieldState.value`, or `TextAreaState.value` in content also tracks a dependency.
Checkbox updates its supplied `checked` state when activated; use `onCheckedChange` for notification or business effects rather than toggling that state a second time.
Passing an editing state directly to its control does not subscribe the parent to every keystroke; the retained control manages its own binding.
Do not mutate state during evaluation or other declaration/frame phases, including states not yet observed by the screen.
Keep external publishers on `StateSource`; its revision snapshots and queued cutoff differ from owner-confined `State.value` reads.
See [screens and state](https://github.com/sya-ri/strata/blob/master/docs/guides/screens-and-state.md) for ownership and [UI sessions](https://github.com/sya-ri/strata/blob/master/docs/development/ui-sessions.md#caller-owned-reactive-state) for dependency lifetimes."""
}

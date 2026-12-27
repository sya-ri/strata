# Modifiers

Modifiers add sizing, painting, semantics, and input behavior to a component.
Build a chain from `Modifier`: the first modifier is outermost and affects the constraints or bounds seen by later ones.
`Modifier` alone is the empty chain; use it as a default value or the empty branch of a conditional.
Custom `Modifier` extension functions work from this same starting receiver.
Changing the chain preserves the component's keyed identity and logical subtree.
See the [component examples](../reference/components.md) and [exact API contracts](https://gh.s7a.dev/strata/).

## Size and padding

`size`, `width`, and `height` request exact non-negative extents clamped to the parent constraints.
`sizeIn`, `widthIn`, and `heightIn` request inclusive ranges; non-overlapping ranges pin to the nearest parent boundary.
`fillMaxSize`, `fillMaxWidth`, and `fillMaxHeight` fill bounded axes and preserve unbounded ones.

`padding` insets the child and adds those insets to its reported size within the parent constraints.
Apply it to a container to inset the whole group, or to individual children to change their boxes.
The combined extent saturates at the [logical coordinate limit](../reference/layout.md#coordinate-limits).

## Fit a design surface

`scaleToFit(contentSize, contentAlignment, allowUpscaling)` lays out a fixed positive design size and uniformly scales its subtree into the constrained outer size.
It does not fill a loose parent by itself.
To use the complete viewport, put `fillMaxSize()` first:

```kotlin
val modifier = Modifier
    .fillMaxSize()
    .scaleToFit(contentSize = IntSize(320, 180))
```

Reversing these calls fills the child inside the design surface instead.
Earlier modifiers use viewport coordinates; later modifiers and the component use design coordinates.
Alignment positions unused space, and a zero outer axis leaves the subtree unplaced.

The default `allowUpscaling = false` shrinks oversized content but preserves logical size when it fits, leaving GUI density to control physical size.
Enable upscaling when the design should also grow with the viewport.
The [rendering contract](../development/rendering.md) defines transformed drawing and input.

## Backgrounds and semantics

| Modifier | Effect |
| --- | --- |
| `background` | Paint a fill before content. |
| `menuBackground` | Paint the active menu texture without changing size. |
| `containerBackground(rows)` | Use generic-container dimensions and matching background regions. |
| `imageBackground` | Paint resource pixels with stretch, tile, or nine-slice mapping. |
| `semantics` | Add a separate unresolved entry without merging descendants. |

Profile-backed backgrounds use the screen's installed Minecraft profile.
Apply them directly to the component or layout that owns the surface.

## Activation

Use `onActivate(enabled, action)` for primary pointer presses and focused Enter or Space presses, including repeated key presses.
An enabled Minecraft `Button` uses its highlighted sprite while hovered or while its logical component owns focus through a modifier.
Painting this cue does not add a Tab stop or an action.
Inspect the highlighted sprite in the active pack with the pointer away from the controls.

Pass the same enabled value to the control and modifier, as in the [counter exercise](../tutorials/first-interface.md#3-predict-the-limit).
The Boolean overload adds no handler or focus target when false.
The source overload retains the binding and accepts input only while the committed value is true.
Other focus modifiers on the same component can still participate in traversal.
Do not also register a simple `onPress` for the same action, because consuming handlers shadow each other.
Use `onPress` when the behavior is pointer-specific.

## Typed component actions

Use `Modifier.onCycle<Int> { ... }` for an integer choice or `Modifier.onSelectionChange<String> { ... }` for a string row key.
A handler that cannot accept the emitted value lets the next outer handler try.
Exceptions inside a matching callback still propagate.

Pass the component state as in `Modifier.onCycle(choices) { ... }` or `Modifier.onSelectionChange(selection) { ... }` to restrict delivery to that instance.
Use this form for generic wrappers and values such as `List<String>`.
The type-only overload cannot verify erased type arguments and adds no handler for such values.
Recompile existing clients to enable runtime type checks.
The JVM compatibility bridges for previously compiled calls retain their original erased dispatch contract.
When recompiling Java source that calls the old two-argument JVM methods, pass the matching state as the second argument before the callback.
The type-only Kotlin overload uses Kotlin runtime type tests, including collection mutability markers.
A runtime type check cannot guarantee that an arbitrary collection implementation accepts mutations.

On JavaScript, a type-only integer handler skips fractions, non-finite values and numbers outside its range.
For example, a `Byte` handler skips `128` and allows an outer `Number` handler to receive it.
A `Float` handler skips finite nonzero values outside the magnitude range of a float.
JavaScript can represent different Kotlin numeric types with the same number.
Bind the handler to the state when the original type or source matters.

## Pointer input and capture

`onPointerEvent` receives typed events and returns an explicit propagation result.
Event-specific helpers include `onPress`, `onRelease`, `onMove`, `onDrag`, and `onScroll`.
Simple press handles the primary button; typed handlers can inspect all buttons.

Use `onCapturedPointerEvent(onCancel, callback)` for gestures that continue outside component bounds.
It captures the button whose press it consumes, then receives moves and matching drags/releases exclusively, even outside ancestor clips.
Other buttons, scrolling, and hover still use ordinary hit testing.
A matching release clears capture; removal, unplacement, detach, close, failure, or input reset cancels it before disposal.
Clear caller-owned gesture state such as a `mutableStateOf` drag flag in `onCancel`.
The callback can also run after screen closure, so avoid reading session-local bindings there.
Updating the callback at the same modifier position preserves capture.

`onHover` reports enter/exit without consuming movement.
It updates on pointer moves/drags and exits on detach; layout movement below a stationary pointer waits for another pointer event.
See [UI sessions](../development/ui-sessions.md#frames-and-input) for dispatch ordering and cleanup failures.

## Tooltips

Use a tooltip for optional detail, such as a full item description.
Check the [decision without hover](screen-design.md#decide-what-needs-words) before moving a condition into a tooltip.
An unavailable action with only `onActivate(false)` adds no focus target.
A tooltip on that control can still respond to the pointer, but Tab cannot reveal the reason this way.
An explicit `onFocusChanged` or `focusable` adds a focus target of its own.
Choose that behavior deliberately and keep any essential explanation available to players who never hover.

Use `Modifier.tooltip("Explanation")` or the `UiText` overload for a label.
Use `Modifier.tooltip { ... }` for a component tree, such as a title with an image preview.
The callback runs during declaration and must emit exactly one root; group multiple components in a `Column`, `Row`, or `Stack`.

```kotlin
Text("Status", modifier = Modifier.tooltip("Current connection status"))

Text("Preview", modifier = Modifier.tooltip(decorated = false) {
    Column {
        Text("Preview title")
        Text("Additional details")
    }
})
```

Both forms default to `decorated = true`, applying the runtime's standard tooltip background, frame, and three-pixel content inset.
Minecraft uses its native tooltip design; Web uses the active theme's standard surface.
`decorated = false` displays only the supplied text or component tree, without the background, frame, or inset.
The four-pixel gap from the target remains in either mode.
The default `delayMillis` is 500; zero shows the tooltip immediately on hover.
Where several anchors overlap, only the first hit in pointer order starts its delay.
For example, a marker on a map takes priority over the map beneath it, even if the map has a shorter delay.
Moving from the marker to the map starts a fresh delay for the map.
This rule applies to tooltips in the same input tree. Ordinary `onHover` observers still track their own bounds.
The tooltip appears below the target, moves above it when needed, and is constrained and clipped to the viewport independently of ancestor clips.
It does not change the target's layout size.

Tooltip content is display-only and never receives pointer input or keyboard focus, even when it contains a button or editor.
Leaving the target, resetting input, or detaching the session hides the tooltip and resets its delay.
Content updates preserve an active delay; changing `delayMillis` restarts it.
Hidden content remains retained and observes state, but its presentation is not measured or painted until shown.
String labels clip to the allocated content viewport.
Component content keeps its ordinary layout constraints; use `TextLayout.Multiline` when custom text must fit a narrower allocation.
Each runtime supports its ordinary component capabilities inside the tooltip; remote declarations additionally require negotiated projection support for the content.

## Keyboard focus and text input

`focusable` accepts keyboard and text focus.
When there is no current owner after layout, the first placed component in logical tree order that accepts focus and requests `initialFocus` receives it.
A primary press focuses the deepest accepting target in its hit path, preferring later-painted siblings.
Focus survives ordinary reconciliation and clears on detach or owner removal.

Use `onKeyEvent`, `onKeyPress`, and `onKeyRelease` for physical keys; use `onTextInput`, `onCharacterInput`, and `onPreedit` for committed text and composition.
`onFocusChanged` observes focus transitions.
Focused modifiers run from innermost to outermost before the component, so a consuming modifier can override editor behavior.

An ignored Tab press traverses visible accepting owners in parent-before-child and sibling paint order, wrapping at either end.
Shift reverses direction; other modifiers do not.
Clip-hidden owners cannot be new candidates, although an already focused owner stays focused until traversal or removal.
Removing a virtualized row clears its focus without reacquiring by key.

Custom editors implement `FocusTargetNode.requiresTextInput` to request native text-input mode and invalidate presentation when that capability changes.
Standard enabled editors supply it automatically; passive key handlers do not enable an IME.
See [text editing](text.md#ime-composition) for composition support.

## Parent-scope modifiers

`weight`, child `align`, and content-position modifiers describe a direct child's relationship to its consuming parent.
Use them only in that parent's scope; the innermost provider for the same key wins.
See [layout](layout.md) and [tiled-image overlays](tiled-images.md#painting-and-overlays).

## Updates and extension

Size and padding changes invalidate measurement, backgrounds invalidate paint, and semantics changes invalidate semantics.
Callback replacement updates live input without invalidating a frame phase; equal values remain clean.
Follow the [Modifier SPI](../reference/modifier-spi.md) when adding retained behavior or parent data.

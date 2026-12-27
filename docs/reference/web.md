# Browser host reference

The [Kotlin/JS and Kotlin/Wasm targets](../guides/web.md#choose-a-browser-target) share a DOM host that supports `UiPresentation.Screen` with `UiInteractionMode.Cursor`.
The [counter example](../guides/web.md) shows how to mount a screen and release its DOM elements.

## Controls and presentation

| Shared UI | Browser behavior |
| --- | --- |
| `Text`, `TextField` and `TextArea` | Native text and editing with the browser's font environment |
| Buttons and tabs | Shared `onActivate` actions. Selection belongs to the caller. A selected tab can display an underline or a custom indicator at its bottom edge. |
| `Checkbox`, `CycleButton` and `Slider` | Caller-owned state and typed actions with pointer and focused keyboard input. The host exposes checked state, selected option or numeric range. Replacing slider state, changing the track width or disabling the control ends the drag. |
| `ProgressBar` and `LoadingIndicator` | Determinate and indeterminate forms of a browser progress element |
| Layout, scrolling and lists | Common layout and input modifiers, `ScrollArea`, `Scrollbar`, `VirtualList` and `SelectionList` |
| Images and navigation | Images, image and nine-slice backgrounds, portable `Canvas` commands, `PlayerHead` and the [shared tiled image and pan/zoom behavior](../guides/tiled-images.md) |
| Menu and container backgrounds | Flat colors with Minecraft's preferred container dimensions |
| `Slot` | Portable item and hover border when unbound. A bound slot reserves an empty cell without inventory input. |

The host records the definition's input policy, including movement, as session metadata.
It cannot forward input to gameplay.
The [host implementation](../../runtime/web/src/webMain/kotlin/dev/s7a/strata/runtime/web/WebUiHost.kt) rejects requests to switch to a HUD or a game interaction mode.

## Initial HTML and ownership

`mountWeb` takes exclusive ownership of a root's children, attaches its session, renders the first frame synchronously and starts receiving native input.
The [ownership check](../../runtime/web/src/webTest/kotlin/dev/s7a/strata/runtime/web/WebRootOwnershipTest.kt) applies across independently loaded JS and Wasm bundles in the same window.
A second call to `mountWeb` with a screen on that root throws `IllegalStateException` before transferring the new definition or installing listeners.
Closing the first host frees the root for another mount.

A host can reuse a DOM tree rendered from a fresh instance of the same factory.
The [adoption tests](../../examples/web/src/jsTest/kotlin/dev/s7a/strata/examples/web/DemoAdoptionTest.kt) check that the original elements survive startup.

| Condition | `mountWebOrNull` result | Definition |
| --- | --- | --- |
| Root is available and either empty or contains matching initial HTML | Live `WebUiHost` | Transferred to the host |
| HUD presentation or root already in use | Null, existing DOM intact | Available for another host |
| Initial HTML mismatch | Null, existing DOM intact | Consumed. Create a new definition to retry. |

Application, DOM and cleanup failures still propagate.
The [initial markup tests](../../runtime/web/src/webTest/kotlin/dev/s7a/strata/runtime/web/WebHydrationTest.kt) cover editor values and configuration.
The serialized and live values, enabled state, length limit and input type or wrapping mode must match.
Generated fragments and standalone documents preserve leading blank lines in a `TextArea`.
For sliders, the minimum, maximum and current value must match the serialized ARIA attributes.
Both targets use [JavaScript number formatting](../../runtime/web/src/webTest/kotlin/dev/s7a/strata/runtime/web/WebControlTest.kt), so a Wasm host can adopt a slider rendered by a JS build.

The next animation frame commits pending state changes.
`host.render(viewport)` applies them synchronously and keeps the supplied logical dimensions for later frames.
Closing the host cancels animation, removes listeners and owned DOM, releases state and tile subscriptions and restores the root's layout styles, touch policy and tab index.
The host releases references to its resource snapshot.
The caller owns prepared fonts and skin sources until all borrowers close.

## Editing and focus

When a keyed update reuses an editor, the native element stays attached and keeps its selection, composition and focus.
During composition, the browser notifies common preedit modifiers.
Confirming an edit updates the shared text state and notifies committed-character modifiers.
Filtering invalid input restores the accepted text and selection even when the shared value did not change.
If an external update shortens the text, the host clamps both selection endpoints to the new length and keeps the selection direction.
Disabling an editor discards its unfinished composition and prevents delayed input events from changing a shared document.
Native deletion, replacement, clipboard and selection behavior stay with the browser.
Application key modifiers may consume shortcuts before native editing.
Tab and Shift+Tab use shared focus traversal, including its visibility and virtualization rules.

A connected `TextArea` contributes its measured range to the shared scroll state.
Each editor applies the shared position within its own bounds, so browser pixel rounding or a collapsed mirror cannot move the other editors.

## Accessibility and input

`Modifier.semantics` exposes roles, accessible names and disabled, selected or checked states in the DOM, even for a control built from layout, image and text primitives.
An outer modifier can override a field supplied by the native component.
The host keeps the DOM element for each action across keyed updates, synchronizes native and shared focus and orders elements by paint order so overlapping editors stay usable.
The shared definition draws the focus indicator for transparent controls.
Button surfaces use native buttons following the [browser button accessibility contract](https://developer.mozilla.org/en-US/docs/Web/Accessibility/ARIA/Reference/Roles/button_role).
Pointer, keyboard and accessibility activation route through common input behavior.
When an action handles Space on press, releasing the key does not activate the button again, even if a tap overlaps the key press.

Pointer coordinates account for CSS scaling of the root.
Pointer capture preserves an active drag outside its initial bounds.
Another pointer or button does not take over the drag.
Cancellation, window blur and close release captured input.
The host normalizes wheel input before shared scroll or map navigation.

Touch taps use pointer events and native editors request the browser's own text input.
The common `PointerGesture` protocol pans maps or scrolls lists on one-finger swipes and magnifies maps on two-finger pinches.
The host waits until release before activating a tap and checks that the same input targets remain under the finger in the same order.
This includes controls behind overlays that can pass the press through.
Changing a hover observer into a press or release handler while the finger is down cancels the tap.
Swiping a row, crossing into a neighboring row or moving another action under a stationary finger does not activate it.
Native editors keep their own touch selection and scrolling behavior.

## Text resolution

Use `WebUiResources.withTextResolver` to supply one synchronous resolver for translated and platform text in both presentation and ARIA attributes.
Pass equivalent resource snapshots to `renderWebHtml` or `renderWebDocument` and `mountWeb` to keep generated markup and native identities aligned.
The resolver receives each translated leaf with its typed arguments intact, or an opaque platform leaf.
Keep it deterministic and independent of live session state because it also runs during DOM presentation.
Return null when a lookup is unavailable.
Translations then display the declared literal fallback or the key.
Unresolved opaque text displays the Unicode replacement character.
Composed labels also resolve to the replacement character if they exceed 65,536 visited nodes or 1,048,576 UTF-16 code units.

Text clips to its allocated box, including when only part of the first line fits.
Multiline layout applies spacing between lines and can mark lines that exceed the width or hide further lines with an ellipsis when the marker fits.
The accessible label keeps the full resolved text even when the visible text is shortened.

## Images and fonts

`WebUiResources` is a caller-owned immutable snapshot of decoded images, explicitly loaded fonts and an optional skin-source resolver.
Prepare it before mounting, and pass it to the resource-aware `mountWeb` overload.
No network request or decoding runs from a component evaluation.
Unregistered images and invalid source regions leave the requested allocation transparent.
A nine-slice background with no usable center stretches the whole image.
Editors revert to the default frame when any custom frame is missing, has no center, or cannot fit the browser bitmap limits.

Use `loadWebImage(url)` to decode browser-accessible images to immutable DrawImage pixels.
For optional images, `loadWebImageOrNull` returns null for invalid data, budget violations and browser failures.
The renderer clips image destinations to the viewport before allocating a bitmap.
Images share 16,777,216 backing pixels per frame and each bitmap axis is limited to 16,384 pixels.
If a high-density display or a large destination exceeds those limits, the renderer reduces the backing resolution while preserving the CSS extent and source mapping.
It recalculates the shared budget and density on every render.
The loader uses anonymous CORS and a pixel budget, rejects unreadable images and releases transient decoding elements on success, failure or coroutine cancellation.
Same-origin authenticated requests follow browser cookie policy.
Cross-origin responses must permit the application's origin, and the deployment's content security policy must allow those resources.

Use `WebFont.load(family, url)` to prepare a browser font before creating a resource snapshot.
Register it under the `ResourceId` used by `UiText.WithFont` or an editor's `font` argument.
Set `defaultFont` for ordinary text.
The same prepared face supplies measurement and native drawing.
A missing or released font uses the prepared default or the selected theme for new declarations.
`WebFont.measure` measures application text with the prepared face.
`WebFont.loadOrNull` lets the application skip a missing optional face before building the snapshot.
`measureOrNull` returns null after release or when measurement fails.
Both optional loaders preserve coroutine cancellation.

The native theme uses browser fonts by default.
If a resource pack supplies the default face, register it explicitly and check glyph coverage in every supported language.
For missing glyphs, the browser may silently substitute a different face with different metrics.

The loader accepts browser-supported TTF, OTF and WOFF resources.
It does not parse Minecraft font JSON, bitmap provider atlases or Unihex archives.
For those pack formats, prepare a licensed browser font from the intended resource data and verify the metrics and glyph coverage independently.
Mapping the same family name to an unrelated system font offers no such guarantee.
The browser and operating system draw the IME candidate window independently of custom editor frames and caret color.

[`WebUiResources`](../../runtime/web/src/webMain/kotlin/dev/s7a/strata/runtime/web/WebUiResources.kt) borrows immutable images.
A new resource-pack generation requires a fresh snapshot and host.
Ordinary asynchronous data revisions retain the current host.

## Player skins

`PlayerSkinSource.Pixels` uses a normalized 64 by 64 skin.
The renderer paints the face before the optional hat.
For current-player, name or UUID lookups, `WebUiResources.skins` must return a stable `StateSource<WebPlayerSkin>` for each active lookup.
The host's network code publishes `Loading`, `Ready` or `Failed`.
`Observe` commits updates at the frame cutoff and closes subscriptions when the head disappears or the host closes.
The resolver owns requests, retries, authentication, legacy-skin normalization, source generations and any external cache.
No browser request is implicitly sent to a third-party avatar service.

Use an application server or another explicitly selected service that provides CORS-compatible skin data.
Keep Minecraft session credentials on the server.
Only expose resources that the application's authorization policy allows that browser to fetch.

See [asset permissions and browser verification](../guides/web.md#assets-and-verification) before publishing.

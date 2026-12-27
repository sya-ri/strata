# Share a UI with the browser

Keep the application definition and its caller-owned state in a Kotlin Multiplatform common source set.
Compile it against `dev.s7a.strata:strata-api-multiplatform`.
Add `dev.s7a.strata:strata-runtime-web` to the browser source set and keep both dependencies on the same Strata release.
Minecraft opening, browser resource preparation, network clients and authentication belong in their respective hosts.
The browser does not need a replacement definition.

The browser host supports native Text, TextField, TextArea, buttons, portable Canvas commands, images, image backgrounds, nine-slice backgrounds, PlayerHead, ScrollArea, Scrollbar, VirtualList, SelectionList and the common layout and input modifiers.
TiledImage, PanZoomState, `panZoom` and `atContentPosition` use the shared retained implementations.
Checkbox, CycleButton and Slider use caller-owned states and the same typed action modifiers as the Minecraft host.
They accept pointer input and focused keyboard input, and publish checked, selected option and numeric range information to the browser.
A slider drag stops changing the value if its state is replaced, its track width changes or the control is disabled.
Tab uses the same caller-owned selection and `onActivate` behavior as on Minecraft.
A selected tab can display its underline or one custom indicator aligned to the bottom of its allocation.
ProgressBar uses a determinate browser progress element and LoadingIndicator uses its indeterminate form.
Menu and container backgrounds use flat colors, with the same preferred container dimensions as Minecraft.
An unbound Slot displays its portable item and hover border.
A bound Slot reserves an empty cell without inventory input because the browser has no active Minecraft menu.
This guide describes the development sources; check the matching release documentation before selecting a published version.

## Choose a browser target

Use Kotlin/JS or Kotlin/Wasm for the same DOM host.
[Kotlin/Wasm is stable](https://kotlinlang.org/docs/whatsnew25.html#kotlin-wasm-is-stable).
Strata opts in to experimental JavaScript interoperability internally.
A browser application can call `renderWebHtml` and `mountWeb` without adding that opt-in.
For a WebAssembly application, declare `wasmJs { browser() }` and call `binaries.executable()` inside that target.
Place the Web runtime dependency, DOM bindings (`org.jetbrains.kotlinx:kotlinx-browser`) and host entry point in `wasmJsMain`.
When the application also declares `js { browser() }`, put shared browser code and dependencies in `webMain` instead.
Gradle selects the matching variant of `strata-runtime-web` and its transitive core and API dependencies.
Use a browser with WasmGC support and serve the generated JavaScript loader alongside the `.wasm` file.
The host requires a DOM and does not target WASI.

## Mount and update

Call `mountWeb(definition, root, viewport)` on the browser agent and retain the returned host for the screen's lifetime.
The host exclusively owns the root's children until close.
Separately loaded JS and Wasm bundles in the same window share this ownership check, so a second mount cannot attach duplicate event handlers to a live screen.
Use `mountWebOrNull` to handle unsupported HUD presentation, a root that already has a live host, or initial HTML that differs from the new screen.
It leaves the existing DOM intact in all three cases.
Native editors must match the serialized and live values, enabled state, length limit and input type or wrapping mode.
Generated fragments and standalone documents preserve leading blank lines in a TextArea.
A HUD or a definition offered to a busy root remains available for another host.
A mismatched screen has already transferred its definition, so retry with a fresh one.
Application callbacks and cleanup failures still propagate.
Update caller-owned state or publish source revisions; the next animation frame commits them through the shared retained engine.
Call `host.render(newViewport)` from the browser resize integration when logical dimensions change.
Keep the same host, keys, editor state, scroll state and navigation state throughout updates and resizing.

The native editing element remains attached across matching keyed reevaluations.
Selection, native composition and focus therefore belong to that element rather than a recreated input overlay.
Composition updates notify common preedit modifiers; confirmed edits update canonical text state and notify committed-character modifiers.
Filtering invalid input restores the accepted text and selection even when the shared value did not change.
Disabling an editor discards its unfinished composition and prevents delayed input events from changing a shared document.
Native deletion, replacement, clipboard and selection behavior stay with the browser.
Application key modifiers may consume shortcuts before native editing.
Tab and Shift+Tab use shared focus traversal, including its visibility and virtualization rules.

Composition with `Modifier.semantics` preserves standard roles, accessible names and disabled, selected or checked state in DOM, including controls drawn from ordinary layout, image and text primitives.
Outer semantic modifiers override matching fields supplied by the native component.
The host retains each logical operation surface across keyed updates, synchronizes native focus with the common owner and places the surface in paint order so an overlapping editor remains usable.
Transparent operation surfaces leave focus visuals to the common definition's painters.
Button surfaces use native buttons following the [browser button accessibility contract](https://developer.mozilla.org/en-US/docs/Web/Accessibility/ARIA/Reference/Roles/button_role).
Pointer, keyboard and accessibility activation route through common input behavior.
When an action handles Space on press, releasing the key does not activate the button again, even if a tap overlaps the key press.

Pointer coordinates account for CSS scaling of the root.
Pointer capture preserves an active drag outside its initial bounds.
Another pointer or button does not take over the drag.
Cancellation, window blur and close release captured input.
Wheel input is normalized before shared scroll or map navigation.
Touch taps use pointer events and native editors request the browser's own text input.
Navigation uses the common PointerGesture protocol: one-finger swipes pan maps or scroll lists, and two-finger pinches magnify maps.
The host waits until release before activating a tap and checks that the same input targets remain under the finger in the same order.
This includes controls behind overlays that can pass the press through.
Changing a hover observer into a press or release handler while the finger is down cancels the tap.
Swiping a row, crossing into a neighboring row or moving another action under a stationary finger does not activate it.
Native editors keep their own touch selection and scrolling behavior.
A connected TextArea contributes its measured range to the shared scroll state.
Each editor applies that position within its own bounds, so browser pixel rounding or a collapsed mirror cannot move the other editors.
OS candidate windows, mobile keyboards and physical touch devices require manual acceptance in addition to automated browser events.

Screen definitions may retain their Minecraft input policy, including Movement.
The browser preserves that policy as session metadata and has no gameplay forwarding target.
HUD presentation and game interaction modes remain unsupported.

## Resolve visible and accessible text

Use `WebUiResources.withTextResolver` to supply one synchronous resolver for translated and platform text in both presentation and ARIA attributes.
Pass equivalent resource snapshots to `renderWebHtml` or `renderWebDocument` and `mountWeb` to keep generated markup and native identities aligned.
The resolver receives each translated leaf with its typed arguments intact, or an opaque platform leaf.
Keep it deterministic and independent of live session state because it also runs during DOM presentation.
Return null when a lookup is unavailable.
Translations then display the declared literal fallback or the key.
Unresolved opaque text displays the Unicode replacement character.
The same fallback bounds composed labels that exceed 65,536 visited nodes or 1,048,576 UTF-16 code units.

Text clips to its allocated box, including when only part of the first line fits.
Multiline layout applies spacing between lines and can mark lines that exceed the width or hide further lines with an ellipsis when the marker fits.
The accessible label keeps the full resolved text even when the visible text is shortened.

## Prepare resources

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
Register it under the ResourceId used by `UiText.WithFont` or an editor's `font` argument; `defaultFont` supplies the application's ordinary font.
The same prepared face supplies measurement and native drawing.
A missing or released font uses the prepared default or the selected theme for new declarations.
Use `WebFont.measure` for application-owned text layout that must use that prepared face.
For optional faces, use `WebFont.loadOrNull` and handle a null result before updating the snapshot.
`measureOrNull` also returns null after release or when measurement fails.
Both optional loaders preserve coroutine cancellation.
Supply complete glyph coverage for every language the application accepts; selecting a family without those glyphs permits the browser's ordinary fallback and does not establish resource-font parity.
Native theme defaults are browser fonts, so a resource-font application must explicitly supply its default font.

The loader accepts browser-supported TTF, OTF and WOFF resources.
It does not parse Minecraft font JSON, bitmap provider atlases or Unihex archives.
Applications using those pack formats must prepare a licensed browser font from the intended resource-font data as part of their asset pipeline, and independently verify metrics and glyph coverage.
Mapping an unrelated system font to a missing pack family is not a verified conversion.
Browser-native IME candidate decoration is owned by the browser and operating system; custom editor frames and caret color do not control the candidate window.

Images remain immutable borrowed snapshots.
The caller owns prepared font handles and must close them after all borrowing hosts close.
Closing a host restores the root’s previous layout styles, touch policy and tab index before another screen can mount there.
Host close cancels animation, removes native listeners, releases state and tile observations, removes owned DOM and releases references to the resource snapshot.
A new resource-pack generation requires a new prepared snapshot and host; ordinary asynchronous data revisions retain the current host.

## Resolve player skins

Direct PlayerSkinSource.Pixels use a normalized 64 by 64 skin.
The renderer paints the face before the optional hat.
For current-player, name or UUID lookups, provide `WebUiResources.skins`, returning a stable StateSource of WebPlayerSkin for each active lookup.
Publish Loading, Ready or Failed from the host's network integration.
The shared Observe implementation commits updates at its frame cutoff and closes subscriptions when the head is removed or the host closes.
The resolver owns requests, retries, authentication, legacy-skin normalization, source generations and any external cache.
No browser request is implicitly sent to a third-party avatar service.

Use an application server or another explicitly selected service that provides CORS-compatible skin data.
Keep Minecraft session credentials on the server.
Only expose resources that the application's authorization policy allows that browser to fetch.

## Assets and verification

Strata does not grant redistribution rights for Minecraft's assets, another resource pack, user skins or proprietary application art.
Host only assets whose license and owner permit the intended public distribution.
Check the [Minecraft Usage Guidelines](https://www.minecraft.net/en-us/usage-guidelines) and each resource pack or font license before publishing an asset bundle.
The interaction acceptance fixture uses original Strata test pixels and glyphs; it does not bundle game assets.

The compiled shared fixture is `integration:web`'s InteractionScenario.
`:integration:web:verifyWeb` drives Chromium, Firefox and WebKit against the built application.
It exercises native editing, synthetic composition during independent updates, focus traversal, scrolling, a large virtual list, map input, resource-font loading, resize identity and terminal release.
Desktop and touch-emulated contexts are recorded separately.
Receipts and screenshots are recreated under `integration/web/build/parity`, with the source revision, bundle hash and browser versions.
Synthetic composition does not prove OS candidate continuity, and touch emulation does not prove physical-device operation.
Record those manual results separately before claiming device or OS-IME acceptance.

For deterministic initial documents and static bundling, see [build and verification](../development/build.md#initial-web-documents).
For navigation and source ownership, see [tiled images](tiled-images.md) and [screens and state](screens-and-state.md).

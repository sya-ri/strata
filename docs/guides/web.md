# Share a UI with the browser

The [browser counter](../tutorials/first-interface.md) uses a `UiDefinition` factory that can also run in Minecraft.
In this smaller version, pressing **Increase** changes **Count: 0** to **Count: 1** without reloading the page.

## Choose a browser target

Kotlin/JS and [Kotlin/Wasm](https://kotlinlang.org/docs/whatsnew25.html#kotlin-wasm-is-stable) use Strata's experimental DOM host.
The 0.4.2 and 0.4.3 tags support only Kotlin/JS in the browser.
For Wasm, choose a release that includes `strata-runtime-web-wasm-js`, as shown in this checkout's [module list](../../release/central-modules.txt).

In a Kotlin Multiplatform application, configure the browser targets in the `kotlin` block of `build.gradle.kts`.
Call `binaries.executable()` inside each target you want to run.

| Browser build | Target configuration | Source set for the entry point and browser dependencies |
| --- | --- | --- |
| Kotlin/JS | `js { browser() }` | `jsMain` |
| Kotlin/Wasm | `wasmJs { browser() }` | `wasmJsMain` |
| Both | Declare both targets | `webMain` for code and dependencies shared by the two targets |

For Wasm, serve the generated JavaScript loader alongside the `.wasm` file and use a browser with WasmGC support.
Strata needs a DOM, so a WASI target cannot run this host.
Strata opts in to experimental JavaScript interoperability internally, so you can call `renderWebHtml` and `mountWeb` without adding that opt-in.

## Choose dependencies

Add Maven Central and declare these dependencies with `implementation` in the indicated source sets.
Use the same Strata version for the API and the runtime.
The [demo build](../../examples/web/build.gradle.kts) shows the Kotlin/JS setup.

| Where to add the dependency | Coordinate | What it supplies |
| --- | --- | --- |
| `commonMain` | `dev.s7a.strata:strata-api-multiplatform` | Screen definitions, state and actions shared with Minecraft |
| Browser source set | `dev.s7a.strata:strata-runtime-web` | DOM rendering, mounting, resources and cleanup |
| Browser source set | `org.jetbrains.kotlinx:kotlinx-browser` | DOM bindings including `kotlinx.browser.document` and `kotlinx.browser.window` |

Gradle selects the matching variants of the web runtime, core and API.
The shorter `strata-api` coordinate supplies only the JVM target.

To use Wasm from this checkout, [publish a local candidate](../development/build.md#packaging-and-publication-checks) for `:api`, `:runtime:core` and `:runtime:web`.
Add `mavenLocal()` to the application's repositories and use the candidate version for both Strata dependencies.

## Mount and update

Add an empty `<div id="strata-root"></div>` to the page and load your application after it.
Put the counter in `src/jsMain/kotlin/Main.kt` for JS or `src/wasmJsMain/kotlin/Main.kt` for Wasm.
If you build both, put it in `src/webMain/kotlin/Main.kt` and load only one bundle on the page.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.runtime.web.mountWeb
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.PageTransitionEvent

private fun counter(): UiDefinition {
    val count = mutableStateOf(0)
    return UiDefinition("Counter") {
        Column(spacing = 8) {
            Text("Count: ${count.value}")
            Button("Increase", width = 100, modifier = Modifier.onActivate { count.value++ })
        }
    }
}

public fun main() {
    val root = document.getElementById("strata-root") as? HTMLElement ?: return
    val host = mountWeb(counter(), root, IntSize(320, 120))
    window.addEventListener("pagehide") { event ->
        if ((event as PageTransitionEvent).persisted.not()) host.close()
    }
}
```

1. Open the page and look for **Count: 0**.
   If the page is blank, check that the element with ID `strata-root` exists when `main()` runs.
   Without it, `main()` returns before mounting the counter.
2. Press **Tab** until **Increase** has focus, then press **Space**.
   The label should read **Count: 1**.
3. Click **Increase** twice to reach **Count: 3**.
4. Reload the page.
   A fresh call to `counter()` starts at zero.

`mountWeb` draws the first frame synchronously on the browser's main thread.
Only one host can own the root's children at a time, even if the page loads separate JS and Wasm bundles.
When the button updates `count`, the host renders the new label after the input handler runs.
The next animation frame picks up any pending state or source changes.

To resize, call `host.render(IntSize(width, height))` with the new logical dimensions from your resize handler.
Reuse the host and keep the same keys and state objects so edits, scroll positions and map navigation survive a resize.
In a single-page application, call `host.close()` before reusing the root for another view.
The example also closes the host on `pagehide` unless the browser caches the page for a return visit.

### Share the counter with Minecraft

Move `counter()` and the imports it uses to `commonMain` in a module with both browser and JVM targets.
Change `private fun counter()` to `internal fun counter()` for callers in the same module or `public fun counter()` for a separate Fabric Mod.
Keep `main()`, `mountWeb` and the DOM imports in the browser source set.

On the [Fabric client thread](screens-and-state.md#open-on-the-local-client), call `counter().open()`.
A `UiDefinition` can open only once.
Each call to `counter()` creates its own count, so pressing **Increase** in Minecraft leaves the browser's count unchanged.

### Start from existing HTML

The [Kotlin/JS demo](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/Main.kt) mounts the counter over HTML generated at build time.
For a complete page, `renderWebDocument` creates the `strata-root` element and a deferred script tag for your application.
For a fragment, put the output of `renderWebHtml` inside your own root and give it `position: relative` and the viewport dimensions in CSS pixels.
Supply a fresh definition with the same initial values, viewport, theme and resources at build time and in the browser.
Check that the label appears with JavaScript disabled and that the original button works once the application loads.

If another host may already own the root, try `mountWebOrNull`.
A busy root or a HUD returns null and leaves both the DOM and the definition untouched.
An [initial HTML mismatch](../reference/web.md#initial-html-and-ownership) also returns null, but consumes the definition while preserving the markup.
Fix the mismatch and retry with a fresh call to the factory.

## Choose portable controls

The [browser controls table](../reference/web.md#controls-and-presentation) lists the differences between hosts.
For example, a bound inventory slot stays empty in a browser.
An unbound slot with a portable item can show a preview.
The browser supports screens with cursor input, so keep gameplay input on the Minecraft side.

### Preserve focus and editing

In the [keyed list](https://strata.s7a.dev/demos/keyed-list/), **Reverse** moves each row with its item.
For an editable list, keep editor state outside the content block and give each row a stable key.
After a reorder, check that focus, selection and composition follow the same item.
See [editor behavior](../reference/web.md#editing-and-focus) for filtering, scrolling and composition.

### Keep actions accessible

Give custom controls an accessible name and role with `Modifier.semantics`.
Check keyboard activation as well as pointer input.
Try a drag outside the initial bounds, then cancel it by switching windows.
The [input contract](../reference/web.md#accessibility-and-input) describes native controls, capture and touch gestures.

## Resolve visible and accessible text

`WebUiResources.withTextResolver` resolves translated or platform text for both the visible label and its accessible name.
Check both with the same input.
Return null for missing translations to use the [declared fallback](../reference/web.md#text-resolution).

## Prepare resources

Before calling `mountWeb`, prepare the images and fonts for its `WebUiResources` argument.

1. Decode permitted images with `loadWebImage` and register them by `ResourceId` in `images`.
2. Load fonts with `WebFont.load` and supply `fonts` and an optional `defaultFont`.
3. Close every host borrowing a font before closing the font itself.

If an image is transparent or text uses the wrong font, check the [lookup rules, formats and limits](../reference/web.md#images-and-fonts).

## Resolve player skins

`PlayerSkinSource.Pixels` displays a prepared skin.
For dynamic lookups, have `WebUiResources.skins` return a [stable source for each active lookup](../reference/web.md#player-skins).
Publish results from the host's network code and keep credentials on the server.

## Assets and verification

Only publish resources you have permission to distribute.
Review the [Minecraft Usage Guidelines](https://www.minecraft.net/en-us/usage-guidelines) and the licenses of packs, fonts, skins and application artwork.

### Verify the mounted UI

Follow the [demo build](../development/build.md#interactive-web-demos) to run the compiled samples locally.
The [browser checks](../development/build.md#initial-web-documents) exercise generated HTML, input and resizing in Chromium, Firefox and WebKit with the Kotlin/JS application.
The [runtime tests](../development/build.md#shared-kotlin-targets) cover both JS and Wasm in headless Chrome.
Test operating-system input methods and touch gestures on real devices separately.

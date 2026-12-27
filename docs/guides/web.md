# Share a UI with the browser

A browser can display the same `UiDefinition` that you use in Minecraft.
Try the [counter](../tutorials/first-interface.md) first, then build a smaller version in your own page.
One press of **Increase** should change **Count: 0** to **Count: 1** without replacing the page.

## Choose dependencies

Use a Kotlin Multiplatform project with a Kotlin/JS browser executable and Maven Central.
Use the same Strata release in both source sets.

| Source set | Dependency | What goes here |
| --- | --- | --- |
| `commonMain` | `dev.s7a.strata:strata-api-multiplatform` | The screen factory, state and actions that work on either host |
| `jsMain` | `dev.s7a.strata:strata-runtime-web` | DOM access, mounting, browser resources and cleanup |

The shorter `strata-api` coordinate only supplies the JVM target.
For `kotlinx.browser` imports, add `org.jetbrains.kotlinx:kotlinx-browser` to `jsMain` as in the [demo build](../../examples/web/build.gradle.kts).
The [published modules](../../release/central-modules.txt) list the coordinates for this checkout.

## Mount and update

Add `<div id="strata-root"></div>` to an HTML page and load your executable bundle after that element.
Keep the element empty for the first run.
Put this example in `jsMain`.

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

1. Open the page. If the button is the first focusable element, press **Tab** once and then **Space**. You should see **Count: 1**.
2. Click **Increase** twice. The label should read **Count: 3**.
3. Reload the page. A fresh call to `counter()` starts at zero.

`mountWeb` draws the first frame and owns the root's children.
The same host applies changes to `count` on the next animation frame.
To resize, call `host.render(IntSize(width, height))` with the new logical dimensions from your resize handler.
Keep the host alive for ordinary updates.
When removing a view in a single-page application, call `host.close()` before reusing its root.
The example also handles navigation away from the page, keeping the host alive when the browser caches the page for a return visit.

To share the screen, move the factory and its Strata imports to `commonMain` and make the function visible to both hosts.
Call it once per opening so each host gets independent state.
The [full demo](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/Main.kt) chooses between several factories and adopts pre-rendered HTML.

### Start from existing HTML

Use `renderWebHtml` for a fragment or `renderWebDocument` for a page.
Supply a fresh definition with the same initial values, viewport, theme and resources at build time and in the browser.
Verify that the label appears with JavaScript disabled and that the existing button works when JavaScript loads.

If the page might already be in use, try `mountWebOrNull`.
A busy root or a HUD returns null before the host takes the definition.
If the initial HTML differs, the attempted mount leaves the markup intact but consumes the definition.
Fix the mismatch and retry with a new definition.
See [initial HTML and ownership](../reference/web.md#initial-html-and-ownership) for editor matching and cleanup.

## Choose portable controls

Use the [browser controls table](../reference/web.md#controls-and-presentation) when adapting an existing screen.
A bound inventory slot has no backing inventory in a browser.
Use an unbound slot with a portable item for a preview.
Use a screen with cursor input for the browser and handle gameplay input on the Minecraft side.

### Preserve focus and editing

Keep editor state outside the content block and use stable keys when items move.
Try the [keyed list](https://gh.s7a.dev/strata/demos/keyed-list/) and reorder its rows.
In an editable list, check that focus, selection and composition stay with the same item after a reorder.
See [editor behavior](../reference/web.md#editing-and-focus) for filtering, scrolling and composition.

### Keep actions accessible

Give custom controls an accessible name and role with `Modifier.semantics`.
Check keyboard activation as well as pointer input.
Try a drag outside the initial bounds, then cancel it by switching windows.
The [input contract](../reference/web.md#accessibility-and-input) describes native controls, capture and touch gestures.

## Resolve visible and accessible text

Use `WebUiResources.withTextResolver` for translated or platform labels.
Check the visible label and its accessible name using the same input.
Return null for missing translations to use the [declared fallback](../reference/web.md#text-resolution).

## Prepare resources

Prepare browser assets before mounting the screen.
Pass the resulting `WebUiResources` to the resource-aware overload of `mountWeb`.

1. Decode permitted images with `loadWebImage` and register them by `ResourceId` in `images`.
2. Load fonts with `WebFont.load` and supply `fonts` and an optional `defaultFont`.
3. Close every host borrowing a font before closing the font itself.

If an image is transparent or text uses the wrong font, check the [lookup rules, formats and limits](../reference/web.md#images-and-fonts).

## Resolve player skins

Use `PlayerSkinSource.Pixels` for a prepared skin.
For dynamic lookups, supply a stable state source through `WebUiResources.skins` and publish results from the host's network code.
Keep credentials on the server.
See [skin source ownership](../reference/web.md#player-skins).

## Assets and verification

Only publish resources you have permission to distribute.
Review the [Minecraft Usage Guidelines](https://www.minecraft.net/en-us/usage-guidelines) and the licenses of packs, fonts, skins and application artwork.

### Verify the mounted UI

Follow the [demo build](../development/build.md#interactive-web-demos) to run the compiled samples locally.
The [browser checks](../development/build.md#initial-web-documents) exercise generated HTML, input and resize behavior in Chromium, Firefox and WebKit.
Test operating-system input methods and touch gestures on real devices separately.

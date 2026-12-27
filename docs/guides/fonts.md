# Load and test offline fonts

Use this guide when a JVM tool needs to load a resource pack, inspect a missing font or render text without starting Minecraft.
[Check a pack override](#check-a-pack-override-without-native-libraries) with two JSON documents or [render a bitmap font](#render-a-bitmap-font-on-a-screen) using an image generated in memory.
If you already have the target's assets, [load the resource stack from disk](#loading-an-offline-resource-stack).

If you are writing an application screen for Fabric, [select a font on the text or editor](text.md#selecting-a-font).
The installed runtime provides the font environment.

## Choose modules and a profile

| Goal | What you need |
| --- | --- |
| Check which font families loaded and why a pack failed | `runtime:minecraft` and Gson |
| Inspect an individual glyph | A snapshot and a [font engine](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-font-engine/index.html) with a [CPU backend](https://gh.s7a.dev/strata/runtime/minecraft-fonts-lwjgl/dev.s7a.strata.runtime.minecraft.font.lwjgl/-lwjgl-minecraft-font-backend-factory/index.html) such as `runtime:minecraft-fonts-lwjgl` |
| Check text on a screen | A complete Minecraft UI profile, a backend for resource fonts and `runtime:headless` to turn drawing commands into pixels |
| Test a button without font resources | The [headless ASCII fixture](headless.md#press-a-button-and-check-the-next-frame), which needs no native font libraries |

A snapshot holds the resolved font families, provider settings and resource bytes.
You can load it once and share it across hosts and threads.
Each host opens its own backend on its owner thread.

## Check a pack override without native libraries

Start with the [Kotlin/JVM and JUnit Jupiter setup](headless.md#check-a-layout-at-two-times-scale).
You can omit the headless dependency for this test.
Add the following dependencies, replacing `<strata-version>` with your Strata version and `<gson-version>` with the Gson version for your target.
For these examples, the [documentation build](../../integration/docs/build.gradle.kts) selects a compatible set of libraries from the [version catalog](../../gradle/libs.versions.toml).

```kotlin
dependencies {
    testImplementation("dev.s7a.strata:strata-runtime-minecraft:<strata-version>")
    testRuntimeOnly("com.google.code.gson:gson:<gson-version>")
}
```

Save this as `src/test/kotlin/FontSnapshotTest.kt`.
The base pack defines `example:route` with a `space` provider that advances the cursor without drawing ink.
A higher-priority pack supplies an incomplete JSON document at the same path.

```kotlin
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontCompatibility
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontDiagnostic
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontSnapshot
import dev.s7a.strata.runtime.minecraft.font.MinecraftMemoryFontAssetSource
import dev.s7a.strata.runtime.minecraft.font.MinecraftTrueTypeRasterizer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Checks which font survives a broken override and identifies the offending pack. */
internal class FontSnapshotTest {
    @Test
    fun skipsMalformedOverride() {
        val path = "assets/example/font/route.json"
        val valid = """{"providers":[{"type":"space","advances":{"A":7}}]}"""
        val base = MinecraftMemoryFontAssetSource("base", mapOf(path to valid.encodeToByteArray()))
        val custom = MinecraftMemoryFontAssetSource("custom", mapOf(path to "{".encodeToByteArray()))
        val snapshot = MinecraftFontSnapshot.load(
            listOf(base, custom),
            MinecraftFontCompatibility(MinecraftTrueTypeRasterizer.FreeType, packFormat = 0),
        )

        assertEquals(setOf(ResourceId("example", "route")), snapshot.fontIds)
        val failure = snapshot.diagnostics.single()
        assertEquals(MinecraftFontDiagnostic.Kind.MalformedDocument, failure.kind)
        assertEquals("custom", failure.source)
    }
}
```

Run `./gradlew test --tests FontSnapshotTest`.
The loader skips the malformed document and keeps the lower-priority family.
The example uses `packFormat = 0` for synthetic packs without overlays.
Loading JSON records the rasterizer choice without opening FreeType.

## Supply resources and native dependencies

For a real pack, supply the exact target's [compatibility settings](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-font-compatibility/index.html), including its pack format, overlay and provider support, and TrueType rasterizer.
The Fabric adapter selects these at its game boundary.
An offline caller must choose them explicitly.
Use [font options](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-font-options/index.html) to capture forced Unicode, Japanese variants and fallback paragraph direction.

For the bitmap test below, keep the previous dependencies and add the following to your test project.
Include `strata-runtime-headless` only once.
Replace the library version placeholders with the set used by the [documentation build](../../integration/docs/build.gradle.kts) and `<native-classifier>` with the classifier for your JVM's operating system and architecture, such as `natives-linux` on Linux x86-64.

```kotlin
dependencies {
    testImplementation("dev.s7a.strata:strata-runtime-headless:<strata-version>")
    testImplementation("dev.s7a.strata:strata-runtime-minecraft-fonts-lwjgl:<strata-version>")
    testRuntimeOnly("com.ibm.icu:icu4j:<icu-version>")
    for (binding in listOf("lwjgl", "lwjgl-stb", "lwjgl-freetype")) {
        testRuntimeOnly("org.lwjgl:$binding:<lwjgl-version>")
        testRuntimeOnly("org.lwjgl:$binding:<lwjgl-version>:<native-classifier>")
    }
}

tasks.test {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
```

Fabric uses the libraries supplied by the game.
An offline tool supplies the Java bindings and native libraries itself.
Check the [backend verification matrix](../../runtime/minecraft-fonts-lwjgl/verification.gradle.kts) when targeting another release.
Run incompatible native library generations in separate JVMs.

## Render a bitmap font on a screen

Copy the test-only [`MinecraftProfileFixture.kt`](../../runtime/minecraft/src/test/kotlin/dev/s7a/strata/runtime/minecraft/MinecraftProfileFixture.kt) from the matching checkout into `src/test/kotlin`, keeping its package declaration.
It supplies the widget textures required for a complete profile.
Save the test below as `src/test/kotlin/BitmapFontTest.kt`.

The test makes an eight-by-eight PNG with a three-pixel white stripe on its left edge.
Its font document maps the letter **A** to the whole image.
A shadowless `Text` draws **AA** so you can measure where the next glyph starts.

```kotlin
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.runtime.minecraft.MinecraftProfileFixture
import dev.s7a.strata.runtime.minecraft.createMinecraftUiHost
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontCompatibility
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontSnapshot
import dev.s7a.strata.runtime.minecraft.font.MinecraftMemoryFontAssetSource
import dev.s7a.strata.runtime.minecraft.font.MinecraftTrueTypeRasterizer
import dev.s7a.strata.runtime.minecraft.font.lwjgl.LwjglMinecraftFontBackendFactory
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Checks the ink and advance of a custom glyph on a headless screen. */
internal class BitmapFontTest {
    @Test
    @OptIn(InternalStrataRuntimeApi::class)
    fun drawsTwoStripes() {
        val white = 0xFFFFFFFF.toInt()
        val stripe = DrawCommand.FillRectangle(IntRect(0, 0, 3, 8), ArgbColor(white))
        val sheet = rasterizeHeadless(listOf(stripe), IntSize(8, 8)).encodePng()
        val document = """
            {"providers":[{"type":"bitmap","file":"example:mark.png",
                           "height":8,"ascent":7,"chars":["A"]}]}
        """.trimIndent()
        val pack = MinecraftMemoryFontAssetSource(
            "marks",
            mapOf(
                "assets/example/font/route.json" to document.encodeToByteArray(),
                "assets/example/textures/mark.png" to sheet,
            ),
        )
        val snapshot = MinecraftFontSnapshot.load(
            listOf(pack),
            MinecraftFontCompatibility(MinecraftTrueTypeRasterizer.FreeType, packFormat = 0),
        )
        assertTrue(snapshot.diagnostics.isEmpty()) { snapshot.diagnostics.toString() }
        val profile = MinecraftProfileFixture.create(fontSnapshot = snapshot)
        val screen = UiDefinition("Marks") {
            Text("AA", font = ResourceId("example", "route"), style = TextStyle.Normal.copy(shadow = null))
        }
        val viewport = IntSize(16, 12)
        createMinecraftUiHost(screen, profile, fontBackend = LwjglMinecraftFontBackendFactory).use { host ->
            host.attach()
            val image = rasterizeHeadless(host.frame(viewport).drawCommands, viewport)
            val expected = listOf(white, white, white, 0, white, white, white, 0)
            assertEquals(expected, List(8) { x -> image.argbAt(x, 0) })
        }
    }
}
```

Run `./gradlew test --tests BitmapFontTest`.
The first row starts with two copies of the same pattern, three white pixels followed by one transparent pixel.
The cursor advances four pixels even though the source image is eight pixels wide.
The family name `example:route` comes from the JSON path, while `example:mark.png` resolves under `textures/`.
A custom-only pack can supply this screen without a default font.

## Loading an offline resource stack

Use this [compiled helper](../../integration/docs/src/main/kotlin/dev/s7a/strata/integration/docs/FontResourceExample.kt) to replace the in-memory pack with real files.
Supply the asset-index JSON, its downloaded objects directory, the client JAR and the root of a custom pack containing `assets/`.
The list runs from lowest to highest priority, so the custom pack takes precedence.
Keep files stable until loading returns.

```kotlin
import dev.s7a.strata.runtime.minecraft.font.MinecraftArchiveFontAssetSource
import dev.s7a.strata.runtime.minecraft.font.MinecraftDirectoryFontAssetSource
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontCompatibility
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontLoadLimits
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontOptions
import dev.s7a.strata.runtime.minecraft.font.MinecraftFontSnapshot
import dev.s7a.strata.runtime.minecraft.font.MinecraftIndexedFontAssetSource
import java.nio.file.Path

/**
 * Loads a shareable snapshot while the caller keeps the exact-target files stable.
 * The custom pack has highest priority; [limits] applies to both index reads and loading.
 * Invalid documents produce diagnostics, enumeration failures propagate, and streams close before return.
 */
internal fun loadFonts(
    clientJar: Path,
    assetIndex: Path,
    objects: Path,
    customPack: Path,
    compatibility: MinecraftFontCompatibility,
    options: MinecraftFontOptions,
    limits: MinecraftFontLoadLimits = MinecraftFontLoadLimits(),
): MinecraftFontSnapshot =
    MinecraftFontSnapshot.load(
        sources =
            listOf(
                MinecraftIndexedFontAssetSource(assetIndex, objects, "Minecraft assets", limits),
                MinecraftArchiveFontAssetSource(clientJar),
                MinecraftDirectoryFontAssetSource(customPack),
            ),
        compatibility = compatibility,
        options = options,
        limits = limits,
    )
```

The built-in sources read files locally and close their streams before returning.
They neither download missing objects nor extract archives to disk.
Directory and indexed-object reads reject paths and symbolic links that escape the selected root.
Changes to the original files leave existing snapshots unchanged.

## Handle missing or rejected resources

Check `snapshot.fontIds` for the family and read `snapshot.diagnostics`.
Use each diagnostic's `kind` to decide what to fix and its `source`, `font` and `message` to locate the input.

| Symptom | Next check |
| --- | --- |
| `PackMetadataFailure` | Inspect the source's `pack.mcmeta` and the overlay rules for the target. |
| `MalformedDocument` | Check the font JSON and its path. A lower-priority definition may still supply the family. |
| `ProviderLoadFailure` | Check the provider's file, format and resource limits. A failed provider can invalidate the whole family. |
| `MissingReference` or `CyclicReference` | Follow each referenced font ID to its document and remove missing links or cycles. |
| The family loaded but a glyph is missing | Verify the exact font ID, provider filters and code point. The resource engine uses the missing glyph for an unknown family. |

For a direct check, open `MinecraftFontEngine(snapshot, LwjglMinecraftFontBackendFactory)` with `use`, request `engine.glyph(font, 'A'.code)` and inspect `engine.diagnostics` afterward.
This includes failures discovered when the engine first prepares the providers.
Keep engine access and cleanup on its creating thread.
Source enumeration and fatal backend errors can throw directly.
See the [loading contract](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-font-snapshot/-companion/load.html) for recovery rules.

The loader supports bitmap, space, reference, Unihex and TrueType providers.
It does not execute Mod-defined providers, load operating-system fonts, run custom shaders or add an emoji renderer.
Resolve translation keys in the caller.

## Bound resource loading

Keep the default [`MinecraftFontLoadLimits`](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-font-load-limits/index.html) unless you have a specific input, expansion, record or decoded-image budget.
Apply the same policy to constructors that read data before `load`, such as the indexed source in the helper.
Review diagnostics before increasing a limit.
A larger raster cache cannot admit a rejected provider.

The limits bound payloads and work, leaving JVM overhead and native memory outside that budget.
Custom [sources](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-bounded-font-asset-source/index.html) and [backends](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-bounded-font-backend/index.html) must bound their own allocations before returning data.

## Numeric provider settings

When spacing changes or a glyph disappears, check the raster dimensions and the target's [TrueType settings](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft.font/-minecraft-true-type-settings/index.html).
An oversized raster can trigger missing-glyph fallback and affect the advance.
The selected native provider determines how signed and zero settings behave.
Non-finite settings and unsafe native operations are rejected.
See [numeric provider evidence](../development/font-verification.md#numeric-provider-evidence) for target-specific metrics and atlas handling.

## Rendering and verification

For a production tool, replace the test fixture with `createMinecraftUiProfile` and call [`fonts(snapshot)`](https://gh.s7a.dev/strata/runtime/minecraft/dev.s7a.strata.runtime.minecraft/-minecraft-ui-profile-builder/fonts.html) alongside the required GUI assets.
Choose either resource fonts or the printable-ASCII glyph table for each profile.
Use `createMinecraftUiProfileOrNull` to keep the previous host when asset declarations are missing, duplicated or incompatible.
Both builders propagate exceptions from your own loaders and callbacks.

To change packs or language options, load a new snapshot and build a new profile and host.
Temporary detachment retains the existing backend for reattachment.
Closing the host on its owner thread releases that backend.
See [font caches](../development/performance.md#resource-font-caches) for the lifetime of decoded images and faces.

Use [headless rendering](headless.md#inspect-the-result) to inspect a frame or save it as a PNG.
To claim a match with Minecraft's renderer, follow the [independent font verification procedure](../development/font-verification.md#acceptance-evidence).

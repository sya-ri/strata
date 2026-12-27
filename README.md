<div align="center">
  <img src="icon.svg" alt="Strata" width="112">
  <h1>Strata</h1>
</div>

Declarative Minecraft UI with reusable components, caller-owned state, and headless rendering.

Create custom screens and HUDs from Fabric Mods or Paper, Folia, and Velocity plugins.
For server-driven UIs, the server or proxy owns the definitions, state, and event handlers, while the required Strata Fabric client Mod renders the interface and delivers player input.
Vanilla clients cannot display these UIs.

[Modrinth](https://modrinth.com/mod/strata-ui) · [Hangar](https://hangar.papermc.io/sya-ri/Strata) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/strata-ui)

This page documents the development sources; for an installed version, use the documentation at its matching [release tag](https://github.com/sya-ri/strata/releases).

<!-- strata-readme-demo:start -->
[![Strata: compose player rows, size the list, and link a scrollbar](docs/readme-demo/demo.gif)](docs/readme-demo/README.md)

[Example](integration/docs/src/readmeExamples/kotlin/dev/s7a/strata/integration/docs/example/ScrollPlayersExample.kt) · [Still frames](docs/readme-demo/README.md)
<!-- strata-readme-demo:end -->

Minecraft screens often mix layout, input, state, resources, and version-specific calls in one class.
Strata separates those responsibilities so an interface can be composed, reused, and tested through a common API.

## What you can build

- Keep one interface as a screen or HUD, switch its presentation, and control game input through its session.
- In a Fabric client, [place a panel in the world](docs/guides/screens-and-state.md#place-a-ui-in-the-world), follow an entity and let players interact with the crosshair.
- Arrange interfaces with rows, columns, wrapping groups, grids, and overlays.
- Compose controls, text editors, scrolling views, images, and Minecraft resource-backed content.
- Add sizing, backgrounds, pointer and keyboard actions, focus, and layout parent data through modifiers.
- Reuse application components or implement custom primitives through the public Element and Node SPI.
- Render portable drawing and semantics in JVM tests, with separate loaded-client verification for native behavior.

The [component overview](docs/reference/components.md) shows the available components with images and compiled examples.
[Complete screens](docs/examples/screens.md) demonstrate how they fit together.
Try the [interactive web demos](https://gh.s7a.dev/strata/demos/) for a counter, progress controls, and a keyed list running in your browser.

<!-- strata-component-showcase:start -->
<!-- Generated file. Do not edit. -->

## Two screens built from components

The [generator](docs/examples/screens.md#screen-industrial) pairs a machine illustration with inventory slots and an energy gauge.
The [milestone screen](docs/examples/screens.md#screen-progress) uses smaller icons from the same set in the active pack's advancement frames.

![Fuel and charge slots around a coal generator](docs/components/screen-industrial.png) ![Generator and battery completed with automation still to do](docs/components/screen-progress.png)

[Browse the components](docs/reference/components.md) or [design a screen for your game](docs/guides/screen-design.md).
<!-- strata-component-showcase:end -->

## Installation

<!-- strata-installation:start -->
### Fabric client and server

Install one Strata runtime matching your game version from [Modrinth](https://modrinth.com/mod/strata-ui), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/strata-ui) or [GitHub Releases](https://github.com/sya-ri/strata/releases).
Players need Fabric API and Fabric Language Kotlin alongside Strata for client-defined and server-driven UIs.
Client Mod UI source compiles against `strata-api` alone.

Get the API from Maven Central and the versioned Mod from [Modrinth Maven](https://support.modrinth.com/en/articles/8801191-modrinth-maven).
Replace `<minecraft-version>` with the exact game version.
For [Minecraft 26.1 and later](https://www.fabricmc.net/2026/03/14/261.html), use the following setup.

```kotlin
repositories {
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") }
        filter { includeModule("maven.modrinth", "strata-ui") }
    }
}

dependencies {
    compileOnly("dev.s7a.strata:strata-api:0.4.2")
    runtimeOnly("maven.modrinth:strata-ui:0.4.2+mc<minecraft-version>")
    runtimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    runtimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
}
```

For Minecraft 1.20 through 1.21.11 with remapping Loom, keep the repositories above and use this dependencies block instead.
[Loom removes nested JAR declarations during remapping](https://docs.fabricmc.net/develop/loom/).
The three `localRuntime` dependencies supply all six shared Strata libraries for development without adding them to your Mod's published dependencies.

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-api:0.4.2")
    modRuntimeOnly("maven.modrinth:strata-ui:0.4.2+mc<minecraft-version>")
    modRuntimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    modRuntimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
    localRuntime("dev.s7a.strata:strata-runtime-minecraft-fonts-lwjgl:0.4.2")
    localRuntime("dev.s7a.strata:strata-runtime-headless:0.4.2")
    localRuntime("dev.s7a.strata:strata-runtime-remote:0.4.2")
}
```

When upgrading from 0.4.2 or earlier, replace the old `dev.s7a.strata` Fabric runtime dependency with this one.
Keep existing Fabric API and Fabric Language Kotlin dependencies if your Mod already declares them.

For Fabric servers, install the same runtime and dependencies on the server and follow the [server guide](docs/guides/fabric-server.md).
Declare it as a required dependency in the consuming Mod so `UiDefinition.open()` always has a presenter in production:

```json
{
  "depends": {
    "strata": ">=0.4.2"
  }
}
```

### Paper, Folia, and Velocity

Download the plugin JAR for your platform from [GitHub Releases](https://github.com/sya-ri/strata/releases) or [Hangar](https://hangar.papermc.io/sya-ri/Strata) and place it in the server or proxy's `plugins` directory.
Keep the client and server/proxy on the same Strata release.
The matching Fabric client Mod is required for every player using the UI.

| Platform | Installed Strata plugin | Consumer dependency (`compileOnly`) |
| --- | --- | --- |
| [Paper / Folia](docs/guides/paper.md) | `strata-runtime-paper-0.4.2-plugin.jar` | `dev.s7a.strata:strata-paper-api:0.4.2` |
| [Velocity](docs/guides/velocity.md) | `strata-runtime-velocity-0.4.2-plugin.jar` | `dev.s7a.strata:strata-velocity-api:0.4.2` |

Add these repositories to either plugin's `build.gradle.kts`:

```kotlin
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}
```

Paper / Folia dependencies:

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-paper-api:0.4.2")
    compileOnly("io.papermc.paper:paper-api:<paper-api-version>")
}
```

Velocity dependencies:

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-velocity-api:0.4.2")
    compileOnly("com.velocitypowered:velocity-api:<velocity-api-version>")
}
```

Replace the platform API version placeholders with versions compatible with your target server or proxy.
See the compiled [Paper example build](examples/paper/build.gradle.kts) and [Velocity example build](examples/velocity/build.gradle.kts) for complete consumer projects.
Do not bundle Strata into your plugin.
Paper consumers declare `depend: [Strata]` in `plugin.yml`; Folia consumers also declare `folia-supported: true`.
Velocity consumers declare a required dependency on plugin ID `strata`.
A Velocity-owned UI needs the client Mod and proxy plugin; install Strata on a Paper backend only when that backend also owns UIs.

The [Paper / Folia guide](docs/guides/paper.md) and [Velocity guide](docs/guides/velocity.md) include compiled examples and the state, threading, and lifecycle contracts.
<!-- strata-installation:end -->

The [compatibility reference](docs/reference/compatibility.md) lists supported targets, artifact names, and Java requirements.

## Open a screen

Create a new `UiDefinition` for each opening and call `open()` on the installed runtime's owner thread.
Compose actions with modifiers, as in this API-only example:

<a id="api-only-open-example"></a>

<!-- strata-api-open-example:start -->
```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Text
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.ui.UiDefinition

/**
 * Opens a confirmation screen on the installed runtime's owner thread.
 */
internal fun openConfirmationScreen(onConfirm: () -> Unit) {
    UiDefinition("Walk to camp?") {
        Column(
            modifier = Modifier.fillMaxSize().menuBackground(),
            spacing = 16,
            horizontalAlignment = HorizontalAlignment.Center,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Your boat will stay at the dock.")
            Row(spacing = 4) {
                Button(
                    "Walk to camp",
                    width = 104,
                    modifier =
                        Modifier.onActivate {
                            onConfirm()
                            close()
                        },
                )
                Button("Stay here", width = 104, modifier = Modifier.initialFocus().onActivate { close() })
            }
        }
    }.open()
}
```
<!-- strata-api-open-example:end -->

[Screens and state](docs/guides/screens-and-state.md) explains definition ownership, state, input, and resource use.

## Build a web screen from source

You can run the same UI with Kotlin/JS or Kotlin/Wasm (`wasmJs`).
Strata's experimental DOM host renders shared definitions with retained native text editors, scroll and virtualized content, portable images, and map navigation.
See [sharing a UI with the browser](docs/guides/web.md) for resource preparation and host ownership, and the [web build guide](docs/development/build.md#initial-web-documents) for executable examples and verification.

## Choose modules

| Module | Use |
| --- | --- |
| `api` | Compile application UI and custom components. |
| `runtime/core` | Integrate the shared retained engine through its runtime contracts. |
| `runtime/remote` | Encode, negotiate, and synchronize server-owned declarations and typed client events. |
| `paper-api` | Compile Paper and Folia plugins against public opening methods and lifecycle events. |
| `velocity-api` | Compile Velocity plugins against public asynchronous methods and lifecycle events. |
| `runtime/paper` | Open server-owned screens and HUDs through an installed Paper or Folia plugin. |
| `runtime/velocity` | Own DSL screens on a Velocity proxy and coordinate backend connection lifetimes. |
| `runtime/headless` | Render portable output and inspect UI behavior without launching Minecraft. |
| `runtime/web` | Build initial HTML and mount supported components into native browser DOM. |
| `runtime/minecraft` | Host profile-backed components and resources in a common runtime. |
| `runtime/minecraft-fonts-lwjgl` | Supply a CPU backend for offline resource-font rendering. |
| `runtime/minecraft-fabric-<version>` | Run the interface as a client Fabric screen on one matching game version. |
| `performance-testkit` | Add shared performance collection and validated comparisons to library or application tests. |
| `detekt-rules` | Check component boundaries, modifiers, retained state, and UI trees with an optional Detekt plugin. |

Versioned Fabric Mods package their common runtime libraries.
Integration modules contain verification and examples and are not published.
See [architecture](docs/development/architecture.md) for dependency boundaries.

The [Paper and Folia](docs/guides/paper.md) and [Velocity](docs/guides/velocity.md) guides cover server-owned screens, HUDs, and their client requirements.

## Performance testkit

The optional [performance testkit](docs/development/performance-testkit.md) collects JVM/JMH timing, allocation and GC evidence, runtime work counts, and native presentation counters.
It checks workload and loaded-binary identities and produces validated summaries and Before/After comparisons.
Supply your real fixtures, actions, readiness conditions, and expected work; use Quick or selected investigations during iteration and standard conditions for acceptance.

Add `dev.s7a.strata:strata-performance-testkit` to JVM test dependencies, or `dev.s7a.strata:strata-performance-testkit-multiplatform` for shared fixtures, and keep its release version aligned with Strata.
JVM collection, validation, aggregation, and comparison run in Java.
See the [testkit guide](docs/development/performance-testkit.md) for setup, collection, and evidence contracts.

## Detekt authoring checks

The optional plugin checks component boundaries, modifier use, retained state, and UI roots.
Apply Detekt with the compatible version from [Strata's version catalog](gradle/libs.versions.toml), enable Maven Central, and add:

```kotlin
dependencies {
    detektPlugins("dev.s7a.strata:strata-detekt-rules:0.3.1")
}
```

Enable the `strata` rules in the project's Detekt configuration and run `./gradlew detektMain` with `strata-api` on the application's analysis classpath.
These rules need type analysis; an untyped `detekt` run does not verify them.
The [authoring checks guide](docs/guides/authoring-checks.md#installation) provides the configuration, check-task wiring, and each rule's incorrect and corrected examples.

## Changelog

See the [changelog](CHANGELOG.md) for release summaries, detailed changes, and upgrade notes.
See the [deprecation list](DEPRECATION.md) for deprecated APIs, replacements, and scheduled removals.

## Documentation

Start with the [documentation index](docs/README.md), then use [layout](docs/guides/layout.md), [modifiers](docs/guides/modifiers.md), and [text and editing](docs/guides/text.md) to build an interface.
The [Dokka API reference](https://gh.s7a.dev/strata/) contains signatures and KDoc; the [Element SPI](docs/reference/element-spi.md) explains custom primitives.
[Contributing](CONTRIBUTING.md) covers development.

The public [Strata skill](skills/strata/SKILL.md) provides checked authoring guidance for AI tools.
Preview it with `gh skill preview sya-ri/strata skills/strata` or install it with `npx skills add sya-ri/strata --skill strata`.

Strata is pronounced “STRAY-tuh” (`/ˈstreɪtə/`), the plural of *stratum*, meaning a layer.
It is available under the [MIT License](LICENSE).

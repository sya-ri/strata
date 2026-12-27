<div align="center">
  <img src="icon.svg" alt="Strata" width="112">
  <h1>Strata</h1>
</div>

Strata is a declarative Kotlin library for building Minecraft screens and HUDs in Fabric Mods and Paper, Folia or Velocity plugins.
Compose layouts from reusable components and keep state in your application.
Strata handles input, updates and drawing.
You can test portable UI behavior on the JVM without launching Minecraft.

[Try a counter](docs/tutorials/first-interface.md) · [Installation](#installation) · [Open a screen](#open-a-screen) · [Documentation](docs/README.md) · [API reference](https://gh.s7a.dev/strata/)

> [!IMPORTANT]
> Players need the Strata Fabric Mod, Fabric API and Fabric Language Kotlin, even when a server or proxy owns the UI.
> Vanilla clients cannot display Strata interfaces.

<!-- strata-readme-demo:start -->
[![Strata: compose player rows, size the list, and link a scrollbar](docs/readme-demo/demo.gif)](docs/readme-demo/README.md)

[Example](integration/docs/src/readmeExamples/kotlin/dev/s7a/strata/integration/docs/example/ScrollPlayersExample.kt) · [Still frames](docs/readme-demo/README.md)
<!-- strata-readme-demo:end -->

## What you can build

- A [screen or HUD](docs/guides/screens-and-state.md) that keeps its state when you switch presentation.
- A [panel in the world](docs/guides/world-displays.md) that follows an entity and responds to the crosshair on a Fabric client.
- A [server or proxy interface](#installation) whose state and actions stay on the host while the client handles layout and input.
- A [browser UI](#build-a-web-screen-from-source) or a [headless test](docs/guides/headless.md) using the same portable components.

Browse [controls, editors and containers](docs/reference/components.md), [complete screens](docs/examples/screens.md) or [interactive web demos](https://gh.s7a.dev/strata/demos/).

<!-- strata-component-showcase:start -->
<!-- Generated file. Do not edit. -->

## Two screens built from components

The [generator](docs/examples/screens.md#screen-industrial) pairs a machine illustration with inventory slots and an energy gauge.
The [milestone screen](docs/examples/screens.md#screen-progress) uses smaller icons from the same set in the active pack's advancement frames.

![Fuel and charge slots around a coal generator](docs/components/screen-industrial.png) ![Generator and battery completed with automation still to do](docs/components/screen-progress.png)

[Browse the components](docs/reference/components.md) or [design a screen for your game](docs/guides/screen-design.md).
<!-- strata-component-showcase:end -->

## Installation

Choose where the UI runs and check the [Minecraft and Java compatibility table](docs/reference/compatibility.md).
This README tracks development.
For an installed version, open the matching [release tag](https://github.com/sya-ri/strata/releases) before copying dependencies.
For [world displays](docs/guides/world-displays.md), compile against a Fabric runtime that includes `WorldDisplay` as well as the API.
The 0.4.2 and 0.4.3 tags predate this extension.

| Where you write the UI | Start here |
| --- | --- |
| Fabric client Mod | [Install Fabric dependencies](#fabric-client-and-server), then [open a local screen](#open-a-screen). |
| Fabric server Mod | [Install the Mod on both ends](#fabric-client-and-server) and [open for a connected player](docs/guides/fabric-server.md). |
| Paper or Folia plugin | [Install the server plugin](#paper-folia-and-velocity) and [create a screen on the player's owner](docs/guides/paper.md#open-a-screen). |
| Velocity plugin | [Install the proxy plugin](#paper-folia-and-velocity) and [queue the opening](docs/guides/velocity.md#definitions-and-state-ownership). |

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

## Open a screen

In a Fabric client Mod, call `openConfirmationScreen` on the Minecraft client thread with the action to perform on confirmation.
Each call creates a fresh `UiDefinition`.
The screen starts with **Stay here** focused.
Both buttons close it, and only **Walk to camp** calls `onConfirm`.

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

See [screens and state](docs/guides/screens-and-state.md) for HUDs, input and resource use.
For a server-owned UI, use the [host entry point](#installation) for the target player.

## Build a web screen from source

The experimental browser runtime supports native text editing, scrolling, virtual lists, portable images and map navigation.
[Share a UI with the browser](docs/guides/web.md) or [build the executable examples](docs/development/build.md#initial-web-documents).

## Choose modules

| Task | Modules |
| --- | --- |
| Declare screens and custom components | `api` for JVM or its multiplatform publication for shared Kotlin. |
| Run on Fabric | `runtime/minecraft-fabric-<version>` for the exact game version. The Mod includes its shared libraries. |
| Integrate a plugin | Compile against `paper-api` or `velocity-api`. Install the matching `runtime/paper` or `runtime/velocity` plugin. |
| Render outside Minecraft | `runtime/web` for browsers, `runtime/headless` for JVM images and `runtime/minecraft-fonts-lwjgl` for offline resource fonts. |
| Implement a host | `runtime/core` for retained behavior, `runtime/minecraft` for profiles and bindings, `runtime/remote` for synchronization. |

[Architecture](docs/development/architecture.md#module-boundaries) describes the dependencies.
Integration modules contain examples and checks and are unpublished.

## Performance testkit

Add `strata-performance-testkit` to JVM tests or `strata-performance-testkit-multiplatform` for shared fixtures.
The [testkit guide](docs/development/performance-testkit.md) covers workloads, quick investigations and validated comparisons.

## Detekt authoring checks

[Configure the optional Detekt plugin](docs/guides/authoring-checks.md#installation) to catch invalid roots, misplaced modifiers and state changes during composition.
Run `./gradlew detektMain` with the application dependencies on the analysis classpath.
The rules require type analysis.

## Changelog

See the [changelog](CHANGELOG.md) for release summaries, detailed changes, and upgrade notes.
See the [deprecation list](DEPRECATION.md) for deprecated APIs, replacements, and scheduled removals.

## Documentation

- [Documentation index](docs/README.md) for tutorials, guides, references and development.
- [Layout](docs/guides/layout.md), [modifiers](docs/guides/modifiers.md) and [text](docs/guides/text.md) for composing an interface.
- [How screens update](docs/explanation/how-screens-update.md) for state and identity.
- [Element SPI](docs/reference/element-spi.md) and [Dokka](https://gh.s7a.dev/strata/) for custom primitives and exact signatures.
- [Contributing](CONTRIBUTING.md) for building and testing Strata.

The public [Strata skill](skills/strata/SKILL.md) provides checked authoring guidance for AI tools.
Preview it with `gh skill preview sya-ri/strata skills/strata` or install it with `npx skills add sya-ri/strata --skill strata`.

Strata is pronounced “STRAY-tuh” (`/ˈstreɪtə/`), the plural of *stratum*, meaning a layer.
It is available under the [MIT License](LICENSE).

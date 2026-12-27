<div align="center">
  <img src="icon.svg" alt="Strata" width="112">
  <h1>Strata</h1>
</div>

Strata is a Kotlin library for building Minecraft screens and HUDs.
You define the layout and how each control responds to input.
Strata [updates the screen](docs/explanation/how-screens-update.md#what-makes-a-declaration-run-again) when the state it reads changes.

<!-- strata-readme-demo:start -->
[![Kotlin layout code beside a scrolling list of player names, roles and Invite buttons](docs/readme-demo/demo.gif)](docs/readme-demo/README.md)

The [walkthrough](docs/readme-demo/README.md) shows how to align the Invite buttons and link a scrollbar to the list in [ScrollPlayersExample.kt](integration/docs/src/readmeExamples/kotlin/dev/s7a/strata/integration/docs/example/ScrollPlayersExample.kt).
<!-- strata-readme-demo:end -->

## Installation

Players need the [Strata Fabric Mod](https://modrinth.com/mod/strata-ui), Fabric API and Fabric Language Kotlin.
Vanilla clients cannot display Strata screens.

For a local screen, compile your UI against `strata-api` and open it from your client Mod.

For a remote screen, install the same Strata release on the [server or proxy](https://strata.s7a.dev/#choose-a-host).
Your Fabric server Mod or Paper, Folia or Velocity plugin handles input and keeps the screen state.
The client draws the interface.

The [installation guide](https://strata.s7a.dev/guides/installation.html) has the Gradle dependencies and manifest entries for each platform.

## Open a screen

<a id="api-only-open-example"></a>

Call [`openMenu()`](integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/OpenMenuExample.kt) on the Minecraft client thread.
Press Enter or click **Back to game** to close the menu.

<!-- strata-api-open-example:start -->
```kotlin
internal fun openMenu() {
    UiDefinition("Game menu") {
        Stack(Modifier.fillMaxSize().menuBackground(), contentAlignment = Alignment.Center) {
            Button("Back to game", modifier = Modifier.initialFocus().onActivate { close() })
        }
    }.open()
}
```
<!-- strata-api-open-example:end -->

In a [two-button dialog](docs/guides/modifiers.md#keyboard-focus-and-text-input), `initialFocus()` determines which button Enter activates when the dialog opens.

## Documentation

Try the [counter demo](https://strata.s7a.dev/demos/counter/) in your browser.
The [tutorial](https://strata.s7a.dev/tutorials/first-interface.html) traces a click from the button handler to the updated label.
For your own project, the [browser guide](https://strata.s7a.dev/guides/web.html) covers Kotlin/JS and Kotlin/Wasm.

<!-- strata-component-showcase:start -->
<!-- Generated file. Do not edit. -->

- [Design a screen that fits Minecraft](docs/guides/screen-design.md)
- [Component catalog with Kotlin examples](docs/reference/components.md)
- [Complete screens](docs/examples/screens.md), including a confirmation dialog and a synchronized inventory
<!-- strata-component-showcase:end -->

You can [test a screen without Minecraft](docs/guides/headless.md) by sending a key press and checking the next frame on the JVM.

## Project

- [All guides and references](https://strata.s7a.dev/)
- [API reference](https://strata.s7a.dev/api/)
- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)
- [MIT license](LICENSE)

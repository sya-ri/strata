<div align="center">
  <img src="icon.svg" alt="Strata" width="112">
  <h1>Strata</h1>
</div>

Build Minecraft screens and HUDs in Kotlin.
Describe what the player should see and what each action does.
Strata updates the screen when the [state it observes](docs/explanation/how-screens-update.md#what-makes-a-declaration-run-again) changes.

[Try a counter in your browser](https://gh.s7a.dev/strata/demos/counter/) and [trace a click through the Kotlin code](docs/tutorials/first-interface.md).

<!-- strata-readme-demo:start -->
[![Strata: compose player rows, size the list, and link a scrollbar](docs/readme-demo/demo.gif)](docs/readme-demo/README.md)

[Still frames](docs/readme-demo/README.md) show how to build the player list in [ScrollPlayersExample.kt](integration/docs/src/readmeExamples/kotlin/dev/s7a/strata/integration/docs/example/ScrollPlayersExample.kt).
<!-- strata-readme-demo:end -->

## Installation

Every player using a Strata interface needs the [Strata Fabric Mod](https://modrinth.com/mod/strata-ui), Fabric API and Fabric Language Kotlin.
A vanilla client cannot display it.

- **Client Mod** — Compile your UI against `strata-api` and open it on the client.
- **Server or proxy** — Install Strata on the host too. Your Fabric server Mod or Paper, Folia or Velocity plugin owns the actions and state. The client draws the interface.

[Choose a host](docs/README.md#choose-a-host) based on where you want to handle player input.
Copy its [Gradle setup](docs/guides/installation.md) and use the same Strata release on both ends.
Check the [changelog](CHANGELOG.md) before upgrading.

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

For a dialog with two choices, [set the initial focus](docs/guides/modifiers.md#keyboard-focus-and-text-input) to decide which button Enter activates.

## Documentation

<!-- strata-component-showcase:start -->
<!-- Generated file. Do not edit. -->

The [screen design guide](docs/guides/screen-design.md) starts with the player's next action.
[Browse the components](docs/reference/components.md) to compare individual controls, then see how they fit together in [complete screens](docs/examples/screens.md).
<!-- strata-component-showcase:end -->

The [guides](docs/README.md) show how to handle input, keep state and [test a screen without Minecraft](docs/guides/headless.md).
Use the [API reference](https://gh.s7a.dev/strata/) to look up signatures and overloads.

To build Strata locally, follow the [contributor guide](CONTRIBUTING.md).
Strata uses the [MIT license](LICENSE).

<div align="center">
  <img src="icon.svg" alt="Strata" width="112">
  <h1>Strata</h1>
</div>

Build Minecraft screens and HUDs in Kotlin.
Describe what the player should see and what each action does.
Strata updates the screen when the [state it observes](docs/explanation/how-screens-update.md#what-makes-a-declaration-run-again) changes.

[Try a counter in your browser](https://gh.s7a.dev/strata/demos/counter/) · [Install Strata](#installation) · [Read the guides](docs/README.md) · [API reference](https://gh.s7a.dev/strata/)

<!-- strata-readme-demo:start -->
[![Strata: compose player rows, size the list, and link a scrollbar](docs/readme-demo/demo.gif)](docs/readme-demo/README.md)

[Example](integration/docs/src/readmeExamples/kotlin/dev/s7a/strata/integration/docs/example/ScrollPlayersExample.kt) · [Still frames](docs/readme-demo/README.md)
<!-- strata-readme-demo:end -->

## Installation

Every player using a Strata interface needs the [Strata Fabric Mod](https://modrinth.com/mod/strata-ui), Fabric API and Fabric Language Kotlin.
A vanilla client cannot display it.

- **Client Mod** — Compile your UI against `strata-api` and open it on the client.
- **Server or proxy** — Install Strata on the host too. Your Fabric server Mod or Paper, Folia or Velocity plugin owns the actions and state. The client draws the interface.

Copy the [Gradle setup](docs/guides/installation.md) for your host and use the same Strata release on both ends.

## Open a screen

<a id="api-only-open-example"></a>

Call `openMenu()` on the Minecraft client thread.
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

[Source with imports](integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/OpenMenuExample.kt) · [Handle two choices](docs/guides/modifiers.md#keyboard-focus-and-text-input) · [Follow a button press](docs/tutorials/first-interface.md)

## Documentation

<!-- strata-component-showcase:start -->
<!-- Generated file. Do not edit. -->

[Screen examples](docs/examples/screens.md) · [Browse the components](docs/reference/components.md) · [Screen design](docs/guides/screen-design.md)
<!-- strata-component-showcase:end -->

[Choose a host](docs/README.md#choose-a-host) · [Test without Minecraft](docs/guides/headless.md) · [Use the Strata skill](docs/guides/installation.md#install-the-authoring-skill)

[Contributing](CONTRIBUTING.md) · [Changelog](CHANGELOG.md) · [MIT license](LICENSE)

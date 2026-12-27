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

A player is about to leave their boat at the dock.
The confirmation screen starts with **Stay here** focused.
Both choices close the screen. Only **Walk to camp** runs the action you supply.

<a id="api-only-open-example"></a>

<details>
<summary>Show the Kotlin example for a Fabric client Mod</summary>

Call `openConfirmationScreen` on the Minecraft client thread.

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

</details>

For a guided first example, [follow a button press from Kotlin to the screen](docs/tutorials/first-interface.md).

<details>
<summary>See more examples</summary>

<!-- strata-component-showcase:start -->
<!-- Generated file. Do not edit. -->

## Two screens built from components

The [generator](docs/examples/screens.md#screen-industrial) pairs a machine illustration with inventory slots and an energy gauge.
The [milestone screen](docs/examples/screens.md#screen-progress) uses smaller icons from the same set in the active pack's advancement frames.

![Fuel and charge slots around a coal generator](docs/components/screen-industrial.png) ![Generator and battery completed with automation still to do](docs/components/screen-progress.png)

[Browse the components](docs/reference/components.md) or [design a screen for your game](docs/guides/screen-design.md).
<!-- strata-component-showcase:end -->

</details>

## Documentation

[Choose a host](docs/README.md#choose-a-host) · [Browse components](docs/reference/components.md) · [Test without Minecraft](docs/guides/headless.md) · [Use the Strata skill](docs/guides/installation.md#install-the-authoring-skill)

[Contributing](CONTRIBUTING.md) · [Changelog](CHANGELOG.md) · [MIT license](LICENSE)

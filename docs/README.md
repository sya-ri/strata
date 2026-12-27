<div class="intro">

# Strata

Build Minecraft screens and HUDs in Kotlin.
Describe the controls and what happens when a player clicks them.
Strata updates the screen when the data changes.

- [Install Strata](guides/installation.md)
- [Try the counter](tutorials/first-interface.md)

[![A scrolling player list with names, roles and Invite buttons](readme-demo/8-bar-screen.png)](readme-demo/README.md)

</div>

## Choose a host

Your code handles input and owns the screen state.
In Minecraft, the [player's client](guides/installation.md#prepare-the-client) needs Strata even when a plugin handles every click.

| Where your code runs | First example |
| --- | --- |
| Fabric client | [Open a local screen](guides/screens-and-state.md#open-on-the-local-client) or [place a HUD](guides/screens-and-state.md#categorize-screens-and-place-huds) |
| Fabric server | [Run a counter on the server thread](guides/fabric-server.md#definitions-and-ownership) |
| Paper or Folia | [Open a screen from a plugin command](guides/paper.md#try-the-example-plugin) |
| Velocity | [Handle player input on a proxy](guides/velocity.md#try-the-example-plugin) |
| Browser | [Mount a counter](guides/web.md#mount-and-update) or open a [live demo](https://strata.s7a.dev/demos/) |
| Headless JVM | [Press a button and check the next frame](guides/headless.md#press-a-button-and-check-the-next-frame) |

## Build a screen

In the [player list walkthrough](readme-demo/README.md), you'll line up the Invite buttons, give long names room and connect a scrollbar.
For a smaller example, the [waypoint editor](guides/screens-and-state.md) shows how a text field and a button share a draft.

- [Choose a component](reference/components.md) or start with a [complete screen](examples/screens.md).
- [Design the screen](guides/screen-design.md), [lay out the controls](guides/layout.md) and [scroll a long list](guides/scrolling.md).
- [Handle clicks and keyboard input](guides/modifiers.md) or [validate text](guides/text.md#check-a-value-before-displaying-it).
- [Load a font](guides/fonts.md), [draw a frame](guides/canvas.md) or [display a tiled map](guides/tiled-images.md).
- [Attach a panel to an entity](guides/world-displays.md) or [bind slots to an open container](guides/screens-and-state.md#connect-minecraft-resources).

[How screens update](explanation/how-screens-update.md) explains why a click can see newer text than a label and how row keys preserve state.

## Look up a contract

The [API reference](https://strata.s7a.dev/api/) lists Kotlin signatures by module.
Use its version menu to switch from the development build to a released version.

| Subject | Reference |
| --- | --- |
| Dependencies | [Minecraft versions, artifacts and Java requirements](reference/compatibility.md) |
| Custom components | [Measurement](reference/layout.md), [Element and Node](reference/element-spi.md), [modifiers](reference/modifier-spi.md) |
| Events and state | [External sources and threading](reference/state-sources.md), [platform events](reference/platform-events.md) |
| Clients | [Browser behavior](reference/web.md), [declaration projection](reference/declaration-projection.md), [remote protocol](reference/remote-protocol.md) |

These guides track `master`.
For upgrades, check the [release notes](../CHANGELOG.md) and [deprecated APIs](../DEPRECATION.md).

## Work on Strata

To check a UI in your own project, [install the Detekt rules](guides/authoring-checks.md) or [add the Strata skill](guides/installation.md#install-the-authoring-skill) to your editor.

To change Strata itself, start with [contributing](../CONTRIBUTING.md), the [architecture](development/architecture.md) and [local checks](development/build.md).
The [documentation guide](development/documentation.md) explains which examples and images the build generates.
See [CI](development/ci.md) for test selection and the [release procedure](development/release.md) for publication.

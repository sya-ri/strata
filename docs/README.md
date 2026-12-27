# Strata documentation

The [counter tutorial](tutorials/first-interface.md) runs in a browser.
For a Minecraft project, [install Strata](guides/installation.md) and open the [game menu](../README.md#open-a-screen).

These pages track the development branch.
For a released build, use the matching Git tag and [release notes](../CHANGELOG.md).

## Choose a host

The host runs the code that handles player actions and updates the screen state.
In Minecraft, the [player's client](guides/installation.md#prepare-the-client) always needs Strata, even when a server plugin handles every click.

| Host | Example |
| --- | --- |
| Fabric client | [Open a local screen](guides/screens-and-state.md#open-on-the-local-client), [place a HUD](guides/screens-and-state.md#categorize-screens-and-place-huds) or [attach a panel to an entity](guides/world-displays.md) |
| Fabric server | [Run a counter on the server thread](guides/fabric-server.md#definitions-and-ownership) |
| Paper or Folia | [Open a screen from a plugin command](guides/paper.md#try-the-example-plugin) |
| Velocity | [Handle player input on a proxy](guides/velocity.md#try-the-example-plugin) |
| Browser | [Choose Kotlin/JS or Kotlin/Wasm](guides/web.md#choose-a-browser-target), [mount a counter](guides/web.md#mount-and-update) or try the [live demos](https://gh.s7a.dev/strata/demos/) |
| Headless JVM | [Check a layout](guides/headless.md#check-a-layout-at-two-times-scale) or [test a button press](guides/headless.md#press-a-button-and-check-the-next-frame) |

## Build an interface

The [waypoint editor](guides/screens-and-state.md) keeps a draft while the player types.
In the [player list](readme-demo/README.md), the Invite buttons line up even when the names and roles vary in length.

- [Screen design](guides/screen-design.md)
- [Component catalog](reference/components.md)
- [Complete screen examples](examples/screens.md)

### Layout and input

- [Keep a button visible beside a long name](guides/layout.md#keep-a-button-visible-beside-a-long-name), [wrap controls](guides/layout.md#flowrow-wrapping) or [center a panel](guides/layout.md#center-a-responsive-panel).
- [Handle button presses](guides/modifiers.md#activation) and [selection changes](guides/modifiers.md#typed-component-actions).
- [Set keyboard focus](guides/modifiers.md#keyboard-focus-and-text-input) or [capture the pointer during a drag](guides/modifiers.md#pointer-input-and-capture).
- [Connect a scrollbar](guides/scrolling.md) or [size a virtual list](guides/scrolling.md#size-a-virtual-list).

### State and content

- [Keep a control's state](guides/screens-and-state.md#own-component-state) and [update part of a form](guides/screens-and-state.md#observe-changing-regions).
- [Validate a draft](guides/text.md#check-a-value-before-displaying-it), [edit a multiline document](guides/text.md#multiline-editing) or [test a font override](guides/fonts.md#check-a-pack-override-without-native-libraries).
- [Display a CPU image](guides/canvas.md#cpu-sources) or [draw map tiles and a marker](guides/tiled-images.md#draw-two-tiles-and-a-marker).
- [Bind slots](guides/screens-and-state.md#connect-minecraft-resources) to an open container as in the [inventory example](examples/screens.md#screen-inventory).

[How screens update](explanation/how-screens-update.md) explains why a click can see newer text than a label and how row keys preserve state.

### Development tools

- [Install the Detekt checks](guides/authoring-checks.md#installation) or [look up a diagnostic](guides/authoring-checks.md#rules-at-a-glance).
- [Install the Strata skill](guides/installation.md#install-the-authoring-skill) for an AI editor or [read its instructions](../skills/strata/SKILL.md).

## Reference

- [API signatures and KDoc](https://gh.s7a.dev/strata/)
- [Minecraft versions, artifacts and Java requirements](reference/compatibility.md)
- [Layout and measurement](reference/layout.md)
- [Element and Node SPI](reference/element-spi.md)
- [Modifier SPI](reference/modifier-spi.md)
- [External state sources and threading](reference/state-sources.md)
- [Platform events](reference/platform-events.md)
- [Browser controls, input and resource limits](reference/web.md)
- [Declaration projection](reference/declaration-projection.md)
- [Remote protocol](reference/remote-protocol.md)

## Changelog

The [changelog](../CHANGELOG.md) links to upgrade instructions for each release.
The [deprecation list](../DEPRECATION.md) gives replacements and planned removal versions for old entry points.

## Develop Strata

[Contributing](../CONTRIBUTING.md) covers local setup and the [repository rules](../AGENTS.md).
The [architecture guide](development/architecture.md) describes how the UI definitions, retained engine and platform adapters fit together.

| Area | Developer guides |
| --- | --- |
| Build and test | [Local checks](development/build.md), [CI selection](development/ci.md#changes-and-job-selection) |
| Runtime | [UI sessions](development/ui-sessions.md), [rendering](development/rendering.md), [font verification](development/font-verification.md) |
| Minecraft support | [Adapter development](development/minecraft-versions.md), [shared-source matrix](development/minecraft-shared-sources.md) |
| Performance | [Performance testkit](development/performance-testkit.md), [measurement boundaries](development/render-monitoring.md), [cache and benchmark criteria](development/performance.md) |
| Documentation | [Maintaining examples and generated pages](development/documentation.md), [testing the Strata skill](development/skill-forward-evaluation.md) |
| Releases | [Release procedure](development/release.md), [Pages deployment](development/release.md#pages-artifacts-and-deployment) |

[Dokka](publication/dokka-module.md) uses a hand-written introduction.
The [Modrinth](publication/modrinth-project.md), [CurseForge](publication/curseforge-project.md) and [Hangar](publication/hangar-project.md) descriptions come from [templates and compiled examples](development/documentation.md#compiled-examples-and-public-skill).

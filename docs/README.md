# Strata documentation

[Try a screen](tutorials/first-interface.md) in your browser or [install Strata](guides/installation.md) in a Minecraft project.
These pages follow development. When using a published build, check its [release notes](../CHANGELOG.md) and open the matching tag.

## Learn by doing

1. [Trace a click through a counter](tutorials/first-interface.md). Predict which buttons will work at the limit and verify the result.
2. [Build a waypoint editor](guides/screens-and-state.md). Give a field initial focus, keep the draft while the screen updates and save the last character typed.
3. [Assemble a player list](readme-demo/README.md). Add a row, give each control room and connect a scrollbar.

## Build an interface

### Choose a host

Where should a click change the application state?
The host owns those actions.
For Minecraft, [set up the player's client](guides/installation.md#prepare-the-client) even when a plugin owns the interface.

| I want to… | Start here |
| --- | --- |
| Show local settings in a Fabric Mod | [Open on the client](guides/screens-and-state.md#open-on-the-local-client) |
| Show information during play | [Place a HUD](guides/screens-and-state.md#categorize-screens-and-place-huds) or [attach a panel to an entity](guides/world-displays.md) |
| Run a counter on the Minecraft server thread | [Fabric server](guides/fabric-server.md#definitions-and-ownership) |
| React to a plugin command on a backend | [Paper and Folia](guides/paper.md#try-the-example-plugin) |
| Own a screen on a proxy | [Velocity](guides/velocity.md#try-the-example-plugin) |
| Share the definition with a browser | [Mount a counter](guides/web.md#mount-and-update) and try the [live demos](https://gh.s7a.dev/strata/demos/) |
| Test a frame or its controls on the JVM | [Check a layout](guides/headless.md#check-a-layout-at-two-times-scale) or [test a button press](guides/headless.md#press-a-button-and-check-the-next-frame) |

### Compose and test a screen

Start with a [screen design](guides/screen-design.md), then compare the [component catalog](reference/components.md) with [complete examples](examples/screens.md).

| Task | Guides |
| --- | --- |
| Fit controls in a small viewport | [Keep a button beside a long name](guides/layout.md#keep-a-button-visible-beside-a-long-name), [wrap controls](guides/layout.md#flowrow-wrapping), [center a panel](guides/layout.md#center-a-responsive-panel) |
| Respond to the player | [Activation](guides/modifiers.md#activation), [selection](guides/modifiers.md#typed-component-actions), [focus](guides/modifiers.md#keyboard-focus-and-text-input), [pointer capture](guides/modifiers.md#pointer-input-and-capture) |
| Update part of a form | [Own the state](guides/screens-and-state.md#own-component-state) and [observe a region](guides/screens-and-state.md#observe-changing-regions) |
| Let the player browse many rows | [Connect a scrollbar](guides/scrolling.md) or [size a virtual list](guides/scrolling.md#size-a-virtual-list) |
| Display and edit text | [Check a draft](guides/text.md#check-a-value-before-displaying-it), [edit a document](guides/text.md#multiline-editing) or [test a font](guides/fonts.md#check-a-pack-override-without-native-libraries) |
| Draw a live image or navigate a map | [Display a CPU image](guides/canvas.md#cpu-sources) or [draw two tiles and a marker](guides/tiled-images.md#draw-two-tiles-and-a-marker) |
| Use items from an open container | [Connect resources and slots](guides/screens-and-state.md#connect-minecraft-resources), [inventory example](examples/screens.md#screen-inventory) |
| Check application code | [Install Detekt checks](guides/authoring-checks.md#installation), [look up a diagnostic](guides/authoring-checks.md#rules-at-a-glance) |

For help in an AI editor, [install the Strata skill](guides/installation.md#install-the-authoring-skill) or [read its guidance](../skills/strata/SKILL.md).

## Understand the design

- [How screens update](explanation/how-screens-update.md) explains how state survives changes, why a click can see newer text than a label and how row keys preserve identity.
- [Architecture](development/architecture.md) describes the boundaries between UI definitions, the retained engine and each platform.

## Look up a contract

| Question | Reference |
| --- | --- |
| Which artifact, game version or JDK? | [Compatibility matrix](reference/compatibility.md) |
| Which parameters and overloads? | [Dokka API and KDoc](https://gh.s7a.dev/strata/) |
| How is space divided? | [Layout contract](reference/layout.md) |
| How do I extend retained behavior? | [Element and Node SPI](reference/element-spi.md), [Modifier SPI](reference/modifier-spi.md) |
| Which state changes can cross threads? | [External state sources](reference/state-sources.md) |
| When has a remote screen actually opened? | [Platform events](reference/platform-events.md) |
| What works in a browser? | [Controls, input and resource limits](reference/web.md) |
| What crosses a remote connection? | [Declaration projection](reference/declaration-projection.md), [remote protocol](reference/remote-protocol.md) |

## Changelog

Use the [changelog](../CHANGELOG.md) to find release notes and upgrade steps.
The [deprecation list](../DEPRECATION.md) maps old entry points to replacements and removal schedules.

## Develop Strata

Start with [Contributing](../CONTRIBUTING.md) and the [repository rules](../AGENTS.md).

| Work | Read |
| --- | --- |
| Build and verify a change | [Local checks](development/build.md), [CI selection](development/ci.md#changes-and-job-selection) |
| Change the engine | [UI sessions](development/ui-sessions.md), [rendering](development/rendering.md), [font verification](development/font-verification.md) |
| Support a Minecraft version | [Adapter development](development/minecraft-versions.md), [shared-source matrix](development/minecraft-shared-sources.md) |
| Investigate performance | [Performance testkit](development/performance-testkit.md), [measurement boundaries](development/render-monitoring.md), [cache and benchmark criteria](development/performance.md) |
| Update examples, docs or the public skill | [Documentation maintenance](development/documentation.md), [independent screen exercise](development/skill-forward-evaluation.md) |
| Publish a version | [Release procedure](development/release.md), [Pages deployment](development/release.md#pages-artifacts-and-deployment) |

The [Dokka introduction](publication/dokka-module.md) and project descriptions for [Modrinth](publication/modrinth-project.md), [CurseForge](publication/curseforge-project.md) and [Hangar](publication/hangar-project.md) are publication inputs.
Check [which source owns each output](development/documentation.md) before editing.

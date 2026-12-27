# Strata documentation

[Try a counter in your browser](tutorials/first-interface.md) or [install Strata](../README.md#installation) to build a Minecraft screen.
These pages track development.
For published artifacts, use the corresponding [release tag](https://github.com/sya-ri/strata/releases).

[Learn by doing](#learn-by-doing) · [Build an interface](#build-an-interface) · [Understand the design](#understand-the-design) · [Look up a contract](#look-up-a-contract) · [Upgrade](#changelog) · [Develop Strata](#develop-strata)

## Learn by doing

- [Follow a button press](tutorials/first-interface.md) from a running demo to its Kotlin source. No Minecraft installation required.
- [Open a confirmation screen](../README.md#open-a-screen) in a Fabric client Mod.
- [Build up a player list](readme-demo/README.md) one change at a time, from the first row to a linked scrollbar.

## Build an interface

### Choose a host

Every Minecraft player using the UI needs the matching Fabric client Mod.
Choose the integration that owns the definition and handles its actions.

| Host | Task |
| --- | --- |
| [Fabric client](guides/screens-and-state.md) | Open a screen, switch to a HUD or [place a panel in the world](guides/world-displays.md). |
| [Fabric server](guides/fabric-server.md) | Open for a connected player on a dedicated or integrated server. |
| [Paper and Folia](guides/paper.md) | Create player-owned state and run handlers on the correct thread or region. |
| [Velocity](guides/velocity.md) | Queue proxy-owned updates and handle backend changes. |
| [Browser](guides/web.md) | Mount shared definitions, prepare resources and preserve editing state. |
| [Headless JVM](guides/headless.md) | Test drawing and semantics without launching Minecraft. |

### Compose and test a screen

| Task | Guides and examples |
| --- | --- |
| Plan the screen and choose controls | [Screen design](guides/screen-design.md), [component catalog](reference/components.md), [complete screens](examples/screens.md) |
| Size a panel and arrange its children | [Layout](guides/layout.md), [modifiers](guides/modifiers.md), [responsive panel](guides/layout.md#center-a-responsive-panel) |
| Keep state and handle input | [State holders](guides/screens-and-state.md#own-component-state), [changing regions](guides/screens-and-state.md#observe-changing-regions), [activation](guides/modifiers.md#activation) |
| Scroll a panel or a list | [Link a scrollbar](guides/scrolling.md), [size a virtual list](guides/scrolling.md#size-a-virtual-list) |
| Display and edit text | [Text and editing](guides/text.md), [offline fonts](guides/fonts.md) |
| Draw a live image or navigate a map | [Canvas](guides/canvas.md), [tiled images](guides/tiled-images.md) |
| Catch mistakes during development | [Install Detekt checks](guides/authoring-checks.md#installation), [find a rule](guides/authoring-checks.md#rules-at-a-glance) |

Try the [interactive demos](https://gh.s7a.dev/strata/demos/) for progress controls and keyed reordering.
For AI-assisted authoring, the [Strata skill](../skills/strata/SKILL.md) links to checked signatures and composition patterns.

## Understand the design

- [How screens update](explanation/how-screens-update.md) explains why state survives reevaluation, how keys work and where server-owned actions run.
- [Architecture](development/architecture.md) explains how the API, retained engine and platform adapters fit together.

## Look up a contract

| Question | Reference |
| --- | --- |
| Which artifact, game version or JDK? | [Compatibility matrix](reference/compatibility.md) |
| Which parameters and overloads? | [Dokka API and KDoc](https://gh.s7a.dev/strata/) |
| How is space divided? | [Layout contract](reference/layout.md) |
| How do I extend retained behavior? | [Element and Node SPI](reference/element-spi.md), [Modifier SPI](reference/modifier-spi.md) |
| Which state changes can cross threads? | [External state sources](reference/state-sources.md) |
| When has a remote screen actually opened? | [Platform events](reference/platform-events.md) |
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

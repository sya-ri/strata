# Documentation maintenance

Keep each contract in one place and link to it from the [index](../README.md).
For generated pages, edit the source listed below and run the corresponding check.

## Choose a check

For prose changes, [build the site](#preview-the-guides) and run the reader checks from the repository root.

```shell
./gradlew :integration:docs:checkDocumentationLinks :integration:docs:checkStrataSkill --configure-on-demand
```

These checks resolve local destinations and fragments, compile the public skill examples and compare generated text.
Open external links separately.
Keep related steps on one page.
When adding a guide, update the [index](../README.md) and the [sidebar](../.vitepress/config.mjs), then follow the new route from the README.

| Changed output | Source or procedure |
| --- | --- |
| [Dependency examples](../guides/installation.md), opening example, generated skill references or distribution descriptions | [Compiled examples and public skill](#compiled-examples-and-public-skill) |
| Animated player list and stills | [README demo](#readme-code-and-screen-demo) |
| Component catalog, complete screens or gallery images | [Headless showcase](#headless-showcase-generation), [resource inputs](#resource-inputs-and-receipts) and [native evidence](#independent-native-acceptance) |
| Supported targets or shared source sets | [Compatibility](#compatibility-reference) or [shared runtime matrix](#shared-runtime-source-matrix) |
| Guides, API site or interactive browser demos | [VitePress](#preview-the-guides) and [Dokka](#api-site-and-pages) |

## Preview the guides

The [documentation site](https://strata.s7a.dev/) reads Markdown and screenshots from `docs/`.
Use the Node.js version in the [site build](../../.github/actions/build-documentation/action.yml) and the pnpm version in [package.json](../../package.json).
Keep the pnpm pin in `devEngines.packageManager` because Kotlin's Yarn reads a top-level `packageManager` from the repository root.
From the repository root, start VitePress with live reload.

```shell
pnpm install --frozen-lockfile --ignore-scripts
pnpm docs:dev
```

Open the local URL printed by VitePress.
Stop the server and run `pnpm docs:build` to render the guides into `build/website`.
The Python checker verifies the navigation, internal links, section IDs and assets.
Use `pnpm docs:preview` to serve the result.

Write relative Markdown links so a reader can follow them in a checkout.
The site resolves links to other guides locally and links to source files on GitHub.
The [release index](../releases/index.md) and [deprecation guide](../deprecations.md) include the root documents.
Edit the originals when published behavior changes.
The files in `docs/publication/` supply other services and have no VitePress route.

## Writing and canonical ownership

| Document | Reader's task | Include |
| --- | --- | --- |
| Root README | Decide whether Strata fits | What the library does, what players need, how to try it and a compiled example. Keep version-specific steps in the installation guide. |
| Documentation index | Find a task or contract | Links by purpose, with separate routes for UI authors and maintainers. |
| Tutorial | Learn through a complete exercise | Starting conditions, actions, visible results and the next task. |
| Explanation | Understand how or why behavior works | One concrete example, the reasons behind the design and links to the exact contract. |
| Guide | Complete an application task | Ordinary use, examples, constraints that affect that choice. |
| Reference and KDoc | Call or implement a contract correctly | Exact semantics, edge cases, ownership, threading, and failures where relevant. |
| Development document | Change or operate Strata | Invariants, procedures, verification boundaries, rationale that code cannot convey. |
| AGENTS.md and skill entrypoint | Make AI implementation decisions | Project-specific rules and routing to details needed for the current task. |
| Release notes | Upgrade from an earlier version | User-visible changes, compatibility, migration. |

Link the README to `CHANGELOG.md`, which summarizes each version and links to its detailed notes under `docs/releases`.
Release services publish the detailed notes verbatim, so each version's notes must make sense on their own.
Maintain the root [deprecation list](../../DEPRECATION.md) whenever a public API is deprecated, replaced, removed, or assigned a removal version.
Record the first released deprecation version, scheduled removal version, replacement, and migration example from source and release history.

Start with the answer or the common use case and link to specialist details.
For a simple declaration, one KDoc sentence may be enough.
Explain an enum value only when its name, display text and enclosing contract leave something unclear.
Parameter and return tags are useful for units, bounds, ownership or other details missing from the signature.
Skip boilerplate about purity, resource use and hypothetical failures in simple helpers.
Use implementation comments for non-obvious decisions and invariants.
Leave generated markers and license notices intact.

Link to [Dokka](https://strata.s7a.dev/api/) and checked AI references for exact declarations.
Write in English and break lines at natural boundaries, usually one sentence per line.
Describe only implemented, tested behavior.
Use layout structure to position components in the showcase.
For padding of 20 logical pixels or more, explain in the source which geometry or native frame requires it.

## Shared runtime source matrix

Run `./gradlew generateMinecraftSharedSources` after changing shared Fabric source ownership.
The [matrix](minecraft-shared-sources.md) groups each runtime's configured main source directories by responsibility and shows which versions use them.
`./gradlew checkMinecraftSharedSources` reports stale output without changing the file.
Both `check` and documentation link verification run it.

## Headless showcase generation

`integration:docs` renders compiled API-only examples on the CPU without launching Minecraft or creating a GPU context.
Disable configuration on demand for the cross-project render tasks.

```shell
./gradlew :integration:docs:generateComponentShowcase --no-configure-on-demand
./gradlew :integration:docs:checkComponentShowcase --no-configure-on-demand
```

The generator writes the component overview, complete screens, their PNGs and receipt, and the README links to the gallery and catalog.
The check rerenders into staging and compares tracked output without modifying it.
The Canvas example uses a portable CPU source.
TiledImage uses independent immutable tiles and an overlay.
These checks cover only the headless output.

## Compatibility reference

`./gradlew :generateCompatibilityDocumentation` renders the typed target matrix and artifact rules into `docs/reference/compatibility.md`.
`./gradlew :checkCompatibilityDocumentation` checks freshness.
Edit the matrix and regenerate the rows.
Confirm native support separately with a successful client run.

## Resource inputs and receipts

Showcase and README render tasks use a client archive, asset index, objects directory, and version manifest.
By default, dedicated Loom asset publications from `integration:minecraft-fabric-26.3` provision them without adding game or graphics classes to the documentation runtime.
To use existing inputs, supply all four properties.
Relative paths resolve from the repository root.

```shell
./gradlew :integration:docs:generateComponentShowcase --no-configure-on-demand -Pstrata.showcase.clientJar=assets/minecraft-client.jar -Pstrata.showcase.assetIndex=assets/index.json -Pstrata.showcase.assetObjects=assets/objects -Pstrata.showcase.versionManifest=assets/version.json
```

Use read-only regular files or directories without symbolic links.
The launcher checks manifests and hashes of consumed objects on every run, even when a build cache is available.
Supply inputs from a trusted source.
Mojang's client, index and object checksums use SHA-1 for format compatibility and cannot authenticate the inputs.
`ShowcaseAssetIntegrity` confines this compatibility exception to one digest factory with a rule-specific Sonar suppression, while retained identities and mutation checks use SHA-256.
Receipts record consumed asset/source identities, logical paths, viewports, GUI scales, output dimensions, origins, and hashes without absolute paths or timestamps.
Unrelated asset-index entries do not invalidate unchanged consumed identities.

The release gallery uses the overview, inventory and progress images from the showcase.
After regenerating any of these images or replacing the project icon, run `./gradlew :checkModrinthProjectAssets`.
Review the changed images at their intended size before copying the reported SHA-256 values into the matching entries in [the project metadata](../../release/modrinth-project.json).
The showcase and skill checks run this comparison without building release artifacts.
Release preparation repeats it on the signed source.

The inventory example also requires `docs/evidence/minecraft-26.3-inventory.png` and its receipt.
The native Slot suite compiles the example.
The documentation generator reads the source without compiling it and checks the dimensions, game version, PNG hash and LF-normalized source hash before copying the image.
Use the native task below to refresh this evidence.

Text previews use GUI scale 2 and other showcase images use scale 1.
Animated examples show time zero, but a native comparison can match any supported animation phase exactly.

## Independent native acceptance

`./gradlew :integration:docs:generateMinecraftShowcaseEvidence` refreshes the native parity receipt and inventory evidence.
`./gradlew :integration:docs:checkMinecraftShowcaseParity` compares fresh native evidence with fresh headless output.
The module's `check` requires both freshness and native acceptance; focused headless tasks do not launch a client.

The loaded 26.3 suite compares native screens, their Fabric reconstructions, and headless frames at fixed viewports with exact ARGB equality.
It separately verifies minimal component definitions, animation phases, native heads, and a server-backed inventory.
Application-specific social rows, industrial controls, and progression graphs remain example compositions.
See [loaded-client verification](build.md#loaded-client-verification) and [font acceptance](font-verification.md#acceptance-evidence) for their independent boundaries.

## Compiled examples and public skill

```shell
./gradlew :integration:docs:generateStrataSkill
./gradlew :integration:docs:checkStrataSkill :integration:docs:checkDocumentationLinks
```

The generator writes eight skill references registered in `StrataGeneratedDocument`, including the inventory frame and artwork recipes.
It also updates the dependency and manifest blocks in the [installation guide](../guides/installation.md), the README opening example and the project descriptions for Modrinth, CurseForge and Hangar.

Edit the skill entrypoint directly for guidance on screen and component selection, content slots, modifier placement, state ownership and review.
The standalone screen design and retained-component references have separate sources.
The checker pairs source declarations with compiled API inventories, validates state/binding fingerprints, and checks byte-exact freshness and repository-local links.
Skill and README examples compile against `:api` alone.
The README shows the [menu function](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/OpenMenuExample.kt) inline and links to its imports.
The skill and distribution pages use the [two-button example](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/OpenScreenExample.kt).
README rendering reuses the compiled examples through a Kotlin compilation association.
Keep release coordinates in the installation guide so the README introduction stays current across releases.
Preserve each marker pair in the guide and README.
Edit the templates or source examples for the content between the markers, then regenerate and check the result.

## README code-and-screen demo

```shell
./gradlew :integration:docs:generateReadmeDemo --no-configure-on-demand
./gradlew :integration:docs:checkReadmeDemo --no-configure-on-demand
```

The generator compiles `src/readmeExamples/kotlin`, renders its exact player-list stages, and synchronizes `docs/readme-demo` and the README marker region.
It uses the same four asset properties, fixed offline skins, zero frame time, fixed geometry, and the bundled licensed typeface.
The visible source separates the panel and roster heading, list and scrolling, and individual row into three complete composition methods, with two spaces per indentation level.
Imports, the screen factory, and player data remain outside the image.
No loaded client or inventory evidence is needed.

Receipts hash sources after CRLF/CR-to-LF normalization and retain exact binary input/output hashes.
The looping GIF uses a shared palette, complete opaque frames, explicit delays, and a final hold without change highlighting; full-color stills retain the original screen pixels.
The stages demonstrate natural sizing, outer width, weight, a fixed eight-player roster, overflow, and linked ScrollArea/Scrollbar behavior with fixed wheel inputs.
Change visual settings and timings in the generator.
The distribution project bodies reuse the demo with absolute GitHub image, compiled-source, and walkthrough links.
Publish the updated image before synchronizing those bodies to the distribution services.

## API site and Pages

`./gradlew :dokkaGenerate` aggregates published modules into `build/dokka/html`, using [the API introduction](../publication/dokka-module.md).
The development API links to VitePress.
A tagged API links to the guides at its own Git revision.

The compiled `examples:web` catalog defines the interactive demos, their descriptions and source links.
`:integration:docs:generateWebDemos` uses the production application and `renderWebDocument` in Chromium to recreate initial HTML without leaving mounted hosts.
The client creates independent initial state and adopts the generated DOM through `mountWeb`.
The documentation harness generates the site, checks it in a browser and captures fresh screenshots.
Track the application sources, shell stylesheet and licensed fonts in the repository.
The Minecraft-inspired theme uses original CSS and a local copy of the [Monocraft typeface](../../examples/web/FONTS.md).
Every generated site includes its license.
`:integration:docs:stageWebDemos` synchronizes verified output into `build/dokka/html/demos` after Dokka completes.
The Pages check depends on this staging task, inventories every demo document and asset, and rejects missing pages or stale HTML against the compiled catalog's generated manifest.
The development demos link to the guides at `/` and the API at `/api/`.
Tagged demos use relative links to their own API.

`./gradlew :integration:docs:checkDokkaPagesStaging` generates the API and demos and checks their HTML links, anchors, assets and source URLs.
`generateDokkaPagesInventory` records sorted public paths and source receipts.
After that check, run `pnpm docs:pages` from the repository root to reproduce the full CI artifact.
It moves the checked Dokka output to `build/website/api/`, moves the current demos to `build/website/demos/` and checks links between the three sections.
Rerun the Gradle staging task before assembling a second time.
See the [release contract](release.md#pages-artifacts-and-deployment) for saved version directories, source receipts, deployment permissions and retention.

## Documentation ownership

Commit contracts, guides, release notes, publication bodies, compiled examples and reproducible images and receipts.
Regenerate checked outputs from their sources.
Use ignored `build/` directories for plans, notes, drafts, status reports, loaded worlds, temporary screenshots, benchmarks and quality reports.
If an incident changes a procedure, document the revised procedure in its guide and keep the incident timeline and service status with the working notes.

# Documentation maintenance

Use this page when editing documentation, comments, or their generators.
The [index](../README.md) owns navigation; each contract has one canonical home.

## Choose a check

For prose changes, run the same reader checks as [PR CI](ci.md#changes-and-job-selection) from the repository root.

```shell
./gradlew :integration:docs:checkDocumentationLinks :integration:docs:checkStrataSkill --configure-on-demand
```

These checks resolve local destinations and fragments, compile the public skill examples and compare generated text.
Open external links separately.
When splitting a page, keep useful entry points at existing headings, update the [index](../README.md) and follow the new route from the README.

| Changed output | Source or procedure |
| --- | --- |
| [Dependency examples](../guides/installation.md), opening example, generated skill references or distribution descriptions | [Compiled examples and public skill](#compiled-examples-and-public-skill) |
| Animated player list and stills | [README demo](#readme-code-and-screen-demo) |
| Component catalog, complete screens or gallery images | [Headless showcase](#headless-showcase-generation), [resource inputs](#resource-inputs-and-receipts) and [native evidence](#independent-native-acceptance) |
| Supported targets or shared source sets | [Compatibility](#compatibility-reference) or [shared runtime matrix](#shared-runtime-source-matrix) |
| API site or interactive browser demos | [Dokka and Pages](#api-site-and-pages) |

## Writing and canonical ownership

Choose detail by the reader's task:

| Surface | Reader needs | Include |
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
Those detailed notes also serve as the standalone publication bodies consumed verbatim by release services.
Maintain the root [deprecation list](../../DEPRECATION.md) whenever a public API is deprecated, replaced, removed, or assigned a removal version.
Record the first released deprecation version, scheduled removal version, replacement, and migration example from source and release history.

Lead with the answer or ordinary use; link to specialist detail instead of repeating it.
A short declaration may need only one KDoc sentence.
Enum values need their own explanation only when their name or enclosing contract is insufficient; duplicating adjacent display text is unnecessary.
Use parameter/return tags when they explain units, bounds, ownership, or another fact absent from the signature.
Do not add boilerplate about purity, lack of resources, or every possible failure to simple helpers.
Implementation comments explain non-obvious rationale and invariants; generated markers and license notices remain intact.

Keep exact declarations in [Dokka](https://gh.s7a.dev/strata/) and checked AI references, rather than hand-maintained copies.
Write English prose with line breaks at semantic boundaries, not a fixed column.
Advertise only implemented, tested behavior.
Showcase layout uses structural arrangement; padding of 20 logical pixels or more needs a geometry or native-frame rationale in its source.

## Shared runtime source matrix

Run `./gradlew generateMinecraftSharedSources` after changing shared Fabric source ownership.
The generated [matrix](minecraft-shared-sources.md) reads each runtime's configured main source directories and groups its version-by-source check tables by responsibility.
`./gradlew checkMinecraftSharedSources` checks freshness without rewriting the document and participates in `check` and documentation link verification.

## Headless showcase generation

`integration:docs` renders compiled API-only examples on the CPU without launching Minecraft or creating a GPU context.
Disable configuration on demand for the cross-project render tasks.

```shell
./gradlew :integration:docs:generateComponentShowcase --no-configure-on-demand
./gradlew :integration:docs:checkComponentShowcase --no-configure-on-demand
```

Generation owns the component overview, complete screens, their PNGs and receipt, and the README links to the gallery and catalog.
The check rerenders into staging and compares tracked output without modifying it.
Canvas uses a portable CPU source; TiledImage uses immutable independent tiles and an overlay.
Native acceptance is separate.

## Compatibility reference

`./gradlew :generateCompatibilityDocumentation` renders the typed target matrix and artifact rules into `docs/reference/compatibility.md`.
`./gradlew :checkCompatibilityDocumentation` checks freshness.
Edit the matrix, not generated rows; a model entry is not evidence of a successful native run.

## Resource inputs and receipts

Showcase and README render tasks use a client archive, asset index, objects directory, and version manifest.
By default, dedicated Loom asset publications from `integration:minecraft-fabric-26.3` provision them without adding game or graphics classes to the documentation runtime.
To use existing inputs, supply all four properties; relative paths resolve from the repository root:

```shell
./gradlew :integration:docs:generateComponentShowcase --no-configure-on-demand -Pstrata.showcase.clientJar=assets/minecraft-client.jar -Pstrata.showcase.assetIndex=assets/index.json -Pstrata.showcase.assetObjects=assets/objects -Pstrata.showcase.versionManifest=assets/version.json
```

Inputs are read-only regular files or directories without symbolic links.
The launcher verifies manifests and consumed object hashes on every run; render tasks do not reuse build-cache evidence.
Mojang's declared client, index, and object checksums require SHA-1 for format compatibility; the caller supplies inputs from a trusted source because these checksums do not authenticate them.
`ShowcaseAssetIntegrity` confines this compatibility exception to one digest factory with a rule-specific Sonar suppression, while retained identities and mutation checks use SHA-256.
Receipts record consumed asset/source identities, logical paths, viewports, GUI scales, output dimensions, origins, and hashes without absolute paths or timestamps.
Unrelated asset-index entries do not invalidate unchanged consumed identities.

The release gallery uses the overview, inventory and progress images from the showcase.
After regenerating any of these images or replacing the project icon, run `./gradlew :checkModrinthProjectAssets`.
Review the changed images at their intended size before copying the reported SHA-256 values into the matching entries in [the project metadata](../../release/modrinth-project.json).
The showcase and skill checks run this comparison without building release artifacts.
Release preparation repeats it on the signed source.

The inventory example additionally requires `docs/evidence/minecraft-26.3-inventory.png` and its receipt.
Its original source is compiled with the native Slot verification suite and remains an explicit documentation input without joining the documentation compiler.
Generation checks dimensions, game version, PNG hash, and the current example's LF-normalized source hash before copying it; refreshing that evidence requires the native task below.
Text previews use GUI scale 2; other showcase images use scale 1.
Animated examples store time zero; native comparison accepts an exact supported animation phase.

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

Generation owns the eight skill references registered in `StrataGeneratedDocument`, including the inventory frame and artwork recipes, the [installation guide](../guides/installation.md) dependency and manifest blocks, the README opening example, and the Modrinth, CurseForge and Hangar project bodies.
The skill entrypoint owns everyday screen and component selection, content-slot composition, modifier placement, state ownership and review decisions.
The standalone screen design and retained-component references are maintained separately.
The checker pairs source declarations with compiled API inventories, validates state/binding fingerprints, and checks byte-exact freshness and repository-local links.
Skill and README examples compile against `:api` alone.
The README shows the [menu function](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/OpenMenuExample.kt) inline and links to its imports.
The skill and distribution pages use the [two-button example](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/OpenScreenExample.kt).
README rendering consumes that compilation's output through a Kotlin compilation association instead of compiling its sources again.
Keep release coordinates in the installation guide so publishing a new version leaves the README introduction alone.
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
Visual settings and timings belong in the generator, not a second prose specification.
The distribution project bodies reuse the demo with absolute GitHub image, compiled-source, and walkthrough links.
Publish the updated image before synchronizing those bodies to the distribution services.

## API site and Pages

`./gradlew :dokkaGenerate` aggregates published modules into `build/dokka/html`, using `docs/publication/dokka-module.md` as its introduction.
The generated build-only include pins GitHub guide links to `strata.sourceRevision`.
Reader guides and images remain in the repository.

The compiled `examples:web` catalog owns the interactive web demos, their descriptions, and source links.
`:integration:docs:generateWebDemos` uses the production application and `renderWebDocument` in Chromium to recreate initial HTML without leaving mounted hosts.
The client creates independent initial state and adopts the generated DOM through `mountWeb`.
The documentation harness owns generation, browser verification, and fresh screenshot evidence; the application sources, shell stylesheet, and licensed font inputs are tracked.
The shell's Minecraft-inspired theme uses original CSS and the locally bundled [Monocraft typeface](../../examples/web/FONTS.md); its license is included in every generated site.
`:integration:docs:stageWebDemos` synchronizes verified output into `build/dokka/html/demos` after Dokka completes.
The Pages check depends on this staging task, inventories every demo document and asset, and rejects missing pages or stale HTML against the compiled catalog's generated manifest.
Demo navigation and assets use relative URLs so the same files work inside an immutable release subtree.

`./gradlew :integration:docs:checkDokkaPagesStaging` generates the site and checks inventoried HTML links, anchors, assets, and hard-coded Pages targets against real staged files.
`generateDokkaPagesInventory` records sorted public paths and source receipts.
The [release contract](release.md#pages-artifacts-and-deployment) owns saved version directories, source receipts, deployment permissions, and retention.

## Documentation ownership

Track canonical contracts, guides, release notes, publication bodies, compiled examples, and deterministic generated images/receipts.
Regenerate checked outputs from their owners.
Keep plans, working notes, status reports, drafts, loaded worlds, transient screenshots, benchmarks, and quality reports under ignored `build/` directories.
Promote durable decisions into their canonical document; leave incident timelines and service-status snapshots out of reader guides.

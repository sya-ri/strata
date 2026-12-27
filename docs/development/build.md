# Build and verification

Run the checks for the modules you changed, then review the results of [CI](ci.md) on your pull request.
See [release publication](release.md) for signing and publishing, or [documentation maintenance](documentation.md) for generated pages.

## Environment

Run commands from the repository root with the checked-in wrapper, `./gradlew` or `.\gradlew.bat` in PowerShell.
Install the Java toolchains declared by the version catalog because the build disables automatic downloads.
The [wrapper configuration](../../gradle/wrapper/gradle-wrapper.properties) and [version catalog](../../gradle/libs.versions.toml) are the source of build-tool and dependency versions.
Common modules use the baseline toolchain, while adapters use their target's required toolchain from the [compatibility reference](../reference/compatibility.md).

Run `python3 gradle/java-toolchains.py` to list the required Java majors and `./gradlew --version` to check the JVM used by the wrapper.

| Task | Procedure |
| --- | --- |
| Edit guides or generated examples | [Documentation checks](documentation.md#choose-a-check) |
| Check a module or run the full suite | [Quality checks](#quality-checks) |
| Build a browser example | [Initial HTML](#initial-web-documents) or [interactive demos](#interactive-web-demos) |
| Verify a Minecraft integration | [Loaded client](#loaded-client-verification), [Paper and Folia](#paper-and-folia-connection-verification) or [Velocity](#velocity-connection-verification) |
| Inspect published artifacts | [Packaging checks](#packaging-and-publication-checks) |

The [settings](../../settings.gradle.kts) restrict Minecraft, Node.js and Yarn artifacts to their declared repositories.
Each Fabric project uses Loom's settings marker.
The JS and Wasm setup tasks resolve distributions through the configured Ivy repositories.
After updating these plugins, use Gradle's `--warning-mode all` to check for duplicate repository registrations.

Set native access options on the worker that loads the binding.
Fabric unit tests and isolated font workers follow the target launcher's LWJGL memory access requirements.
Only the explicit unsafe classifier gets the legacy permission.
For older JOML bindings that use legacy unsafe access on the current JDK, Fabric tests use JOML's NIO path for world transforms.
Standalone documentation workers use the foreign memory backend.
Before changing these arguments for a new binding, check the official client manifest and the isolated font comparison worker.

## Quality checks

Wait for the checks selected by PR CI before review.
To reproduce the full manual CI run locally, use the complete suite.

```shell
./gradlew check koverHtmlReport koverXmlReport -Pkover
```

The unqualified `check` includes each selected project's checks; `:check` alone checks only the root project.
The full command includes development and production loaded-client gates, isolated CPU font contracts, and configured native-to-offline comparisons.
First release preparation runs the same inventory through the qualified [partitioned release route](release.md#prepare-and-publish), with the original command available as its `full` fallback.

For a smaller local build, select a project model that includes the tasks you need.

| Gradle properties | Supported work |
| --- | --- |
| `-Pstrata.jvmOnly=true` | Isolated JVM tests, fixture verification, benchmark preparation and collection as described in the [performance testkit](performance-testkit.md#collection-ownership) |
| `-Pstrata.webOnly=true` | Browser checks for Kotlin/JS and Kotlin/Wasm, their JVM parity dependencies and the project-local Kover dependencies of `:integration:web:check` |
| `-Pstrata.minecraftSourceOnly=true -Pstrata.minecraftVersions=26.3` | Local compilation, module tests, lint and ABI checks for the selected Fabric runtimes, integrations and common dependencies |

Scoped models reject requests for full verification.
Root coverage reports and IDE or Qodana imports require the whole project, including all versioned runtimes and integrations.
The component benchmark `check` and published inventory checks also require the complete model when using `strata.webOnly`.

For Fabric source work, specify at least one exact supported version and avoid duplicates.
Task options, selected tasks, toolchains, native fixtures and resource limits stay the same.
The version flag alone keeps the complete model for mixed source requests.
Do not combine the source-only properties with JVM or Web mode, IDE imports or Qodana.
Use the regular full or native build for complete checks, publication, Kover and loaded clients.

Every Kotlin compilation uses explicit API mode and treats warnings as errors.
Canvas GUI-consumption hooks compile against the Mixin and MixinExtras versions already supplied by the configured Fabric Loader.
Those dependencies are compile-only, remain in the version catalog, and add neither a nested runtime library nor a Fabric rendering API requirement.
The exact Loader dependency versions are checked against [its primary build configuration](https://github.com/FabricMC/fabric-loader) and the [MixinExtras setup contract](https://github.com/LlamaLad7/MixinExtras#setup).
Detekt and Kotlinter are applied to all project modules.
Root Detekt also analyzes the production and test sources of `build-logic`; the included build owns their compilation, formatting, ABI and TestKit checks.
Detekt reads each project's configured Kotlin source sets after version-specific roots and filters are applied, including shared runtime code, loaded tests, and compiled documentation examples.

Run `./gradlew :koverHtmlReport :koverXmlReport -Pkover` to generate aggregate coverage without enforcing a threshold.
Each fully qualified root task runs the JVM suite selected by `koverJvmTests` first and avoids same-named tasks in unrelated projects.
`gradle/kover-jvm-projects.txt` lists modules with ordinary JVM tests.
It excludes remapped adapters without tests, loaded-client-only integrations and benchmarks so coverage skips unrelated Loom projects.

## Shared Kotlin targets

The API and retained core publish JVM variants at `strata-api` and `strata-runtime-core`.
Fabric bundles the same JVM archive names as before the multiplatform migration.
Multiplatform consumers select `strata-api-multiplatform` and `strata-runtime-core-multiplatform`.
Gradle metadata selects the existing artifacts for JVM, `-js` artifacts for JavaScript and `-wasm-js` artifacts for browser Wasm.
The release inventory includes all targets.

The JS and Wasm targets set the compiler's [`-Xklib-relative-path-base` option](https://kotlinlang.org/docs/native-libraries.html#using-relative-paths-in-klibs) to the root project directory so KLIB source paths are relative to the checkout.
This compiler input is part of the source identity.
When it changes, preserve the complete original archives and record new compiled pins during qualification.

The API, core and Web runtime share browser implementations in `webMain`.
Common API and core tests run on the JVM, on JavaScript in Node.js and headless Chrome, and on Wasm in headless Chrome.
JVM-only concurrency tests use real threads.
Run `./gradlew "-Pstrata.webOnly=true" :api:wasmJsBrowserTest :runtime:core:wasmJsBrowserTest :runtime:web:wasmJsBrowserTest :runtime:web:jsBrowserTest` to test the API and core on Wasm and the Web runtime on both browser targets.

Published multiplatform modules also compile and package their common metadata during `check`, so target-specific implementations cannot conceal invalid shared declarations until publication.
KMP documentation uses Dokka HTML in the conventional `javadoc` classifier because the Javadoc output plugin does not support multiplatform declarations.

## Initial web documents

The demo and integration applications target ES2015 and ship one deferred JavaScript file each.
Their production builds use Kotlin dead code elimination and check minified sizes before compression.
The build fails if a single asset or the combined entry point exceeds the application's budget.
The [demo budget](../../examples/web/webpack.config.d/production-size.js) covers the interactive catalog.
The [integration budget](../../integration/web/webpack.config.d/production-size.js) also covers the browser verification and performance fixtures.
Applications using the published libraries can set their own limits.
Separate source maps embed Strata sources under a virtual webpack root so debugging does not depend on the build machine's checkout path.

The browser runtime exposes `renderWebHtml` for container markup and `renderWebDocument` for a complete document with initial content and a deferred application script.
Both render synchronously in a browser environment and release retained nodes and subscriptions before returning.
They do not schedule animation frames or install input listeners.
The complete document uses a relatively positioned `strata-root` container with the supplied viewport dimensions in CSS pixels.
Its application script must create an independent definition from the same deterministic initial values and call `mountWeb` with that container and viewport.
Initial child identities, element kinds, and supported presentation values are validated before adoption; mismatches fail without modifying the generated children.
Bundle the application, copy its assets and supply the script URL when rendering, then write the returned document to disk.
Run `./gradlew :runtime:web:check` to verify document generation, adoption, reactive content, and retained DOM identity in headless Chrome.

Run `./gradlew :integration:web:buildWeb` to build the `integration:web` example.
It bundles Kotlin/JS with webpack, renders an independent initial definition in a build browser, and writes `integration/web/build/site/index.html` beside the application bundle and copied resources.
The emitted site needs only a static HTTP server.
It includes `index.html` with native styling and `minecraft.html` with `WebTheme.Minecraft`.
The theme uses original CSS and browser monospace text, with no dependency on game assets or native font libraries.
Build and mount must use the same theme; adoption rejects mismatches before modifying initial markup.
The full-document renderer includes theme CSS before the body, and interactive hosts release their own stylesheet on close.

Make sure Node.js is on `PATH`.
Kotlin's npm installation resolves Playwright from the version catalog and `installWebBrowsers` installs the matching engines.
Run `./gradlew :integration:web:check` to compare the shared scenario's Minecraft semantics and headless rasterization with Chromium, Firefox, and WebKit state transitions.
On a Linux machine that still needs browser system packages, add `-Pstrata.web.installSystemDependencies=true` to let Playwright install them with its matching browsers.
PR CI runs this same verification on Linux and Windows; browser screenshots and receipts are retained separately for each operating system.
The browser check opens the emitted document with JavaScript disabled first, then verifies startup adoption, native button actions, ordinary conditionals, and keyed sibling identity.
Fresh screenshots and comparison receipts are written to `integration/web/build/parity` on every browser verification run.
The comparison checks labels and state transitions, allowing platform differences in typography and geometry.
Both themes are verified in each browser, including disabled button behavior and determinate progress.

The same site includes `interactions.html`, whose common definition exercises native editors, scrolling, virtual rows, tiled navigation and explicitly prepared original image and font resources.
Browser verification covers desktop and touch-emulated contexts, records synthetic composition and navigation separately, and checks retained identity through updates and resize plus source release on close.
OS input-method candidates and physical-device touch require separate manual acceptance.
See [sharing a UI with the browser](../guides/web.md) for a working example and the [browser host reference](../reference/web.md) for the input and resource contracts.
Browser tasks share the loaded-client execution service when client verification is explicitly serial.
In [automatic or fixed parallel correctness verification](ci.md#build-configuration-and-concurrency), browser tasks wait for the selected Minecraft clients so they do not contend for the desktop graphics device.

## Interactive web demos

The unpublished `examples:web` browser application contains the compiled counter, progress, and keyed-list factories.
Run `./gradlew :integration:docs:generateWebDemos` to bundle that application and render initial documents in version-matched Chromium.
Serve `integration/docs/build/web-demos/generated` with a local static HTTP server to browse the demos alone.
To follow links back to the guides and API, [assemble the full site](documentation.md#api-site-and-pages).
Run `./gradlew :runtime:web:check :examples:web:check :integration:docs:checkWebDemos` to check the runtime, deterministic factories, production adoption, pointer interactions, and current/release URL prefixes.
The checker recreates screenshots under `integration/docs/build/web-demos/evidence` on every run.
The browser installation task preserves browser binaries belonging to other Playwright versions so tagged sites can rebuild independently.
On Linux CI, add `-Pstrata.webDemoInstallSystemDependencies=true` to install Chromium's operating-system dependencies as well; local builds install only the browser binary.
The Playwright version belongs in the version catalog, and browser provisioning caches are separate from freshly generated acceptance evidence.

## Generated source-backed component overloads

`api/state-components.gradle.kts` derives source-backed overloads from the maintained literal declarations and selected reactive parameters.
Run `./gradlew :api:generateStateComponentOverloads` after changing those inputs.
Each component owns an `Observed<Component>Components.kt` file and matching `Observed<Component>CompileCases.kt` compilation cases.
The JVM source set separately contains generated `LegacyObserved<Component>Components.kt` binary bridges.
The generator removes obsolete files carrying its generated marker; handwritten helpers, including `ObservedTextComponents.kt`, remain separately maintained.
`:api:checkStateComponentOverloads` rejects missing, unexpected, or stale generated files without rewriting them.

Current overloads use their per-component JVM file facades.
The legacy bridges share the former `ObservedComponentsKt` multifile facade and retain its method descriptors, including default-argument helpers.
They use `DeprecationLevel.HIDDEN` to keep compiled Kotlin callers linked while recompilation selects the current declarations; remove them in 1.0.0 according to the [deprecation list](../../DEPRECATION.md).
Keep the explicit generated-file lists in `.sonarcloud.properties` and `qodana.yaml` aligned when adding or removing a generated component; [CI](ci.md) describes the analysis boundary.

## Packaging and publication checks

When artifact packaging or publication definitions change, run `./gradlew publishToMavenLocal` and inspect artifact contents and publication metadata.
Controller-only changes use isolated publication fixtures and do not rebuild the product.
Remapped Fabric publications remove the raw sources artifact from the Java component and retain the remapped artifact attached by Loom; the Maven publishing plugin must not attach a second raw sources JAR.
The release inventory preserves every configured artifact suffix so its validator rejects classifier collisions and missing binary, sources or Javadoc artifacts before publication.
Source archive verification also requires source files and rejects compiled classes.
Published Dokka JARs use the bundled minified jQuery UI script and stylesheet at the URLs already linked by JVM pages.
The archive task omits unused library copies, theme variants and italic font files and checks the packaged pages for references to the removed paths.
After a Dokka template change, inspect a JVM and a multiplatform Javadoc JAR offline and check navigation, search and fonts.
The Pages site serves Dokka's original output under `/api/`.
The published `detekt-rules` module uses the same signed binary, sources, Javadoc, license, metadata, and ABI checks as other JVM publications.
Run `./gradlew verifyPublishedAuthoringChecks` to resolve the plugin through `detektPlugins` and compile and analyze the [authoring guide](../guides/authoring-checks.md) examples in a standalone build.
This check is also part of the release's `verifyPublishedConsumer` gate.
For local consumer verification, pass `-PstrataLocalVersion=<candidate-version>` to the required modules' `publishToMavenLocal` tasks to publish an explicit candidate without changing the default release version.
The isolated repository includes the versioned `dev.s7a.strata:strata-runtime-minecraft-fabric-<minecraft-version>` artifacts for pre-release checks.
Use this coordinate only with the local candidate repository and switch back to [Modrinth Maven](../guides/installation.md#fabric-client-and-server) for released runtimes.
The [release procedure](release.md) defines external publication and credentials.

Each versioned Fabric artifact packages the `api`, `runtime:core`, `runtime:remote`, `runtime:headless`, `runtime:minecraft`, and `runtime:minecraft-fonts-lwjgl` jars under `META-INF/jars` exactly once.
Its Java toolchain and distribution mapping follow the typed target matrix summarized in the [compatibility reference](../reference/compatibility.md).
Unobfuscated clients use the catalog-selected Fabric Loom plugin in no-remap mode; remapped clients compile against official Mojang mappings and remap their distribution jars with the catalog-selected remap plugin.
Every versioned Fabric runtime module declares an exact Minecraft requirement and catalog-derived Loader, Fabric Language Kotlin, and Java lower bounds; Fabric API is a required externally installed runtime dependency.
Remapped runtimes declare Loader through Loom's `modCompileOnly` configuration so their own installer metadata and Mixin libraries are resolved even when no integration project is configured.
Unobfuscated runtimes use `compileOnly`, which their Loom dependency pipeline processes directly.
The shared artifact verifier requires exact catalog-derived Loader and Mixin identities in the final JAR manifest, rejecting missing, unresolved, or mismatched build metadata without rewriting the archive; every Maven publication runs the artifact and publication-metadata verifiers before uploading or installing files.

Integration jar remapping includes the GameTest compile classpath because those jars also package the GameTest source set; this lets Loom resolve inherited Minecraft methods through the external runtime's screen hierarchy.
The production loaded suite calls an inherited screen method through the concrete public runtime type to verify that boundary after remapping.

## Loaded-client verification

The Paper plugin distribution is `:runtime:paper:pluginJar`; its classifier is `plugin` and its archive includes Kotlin and the shared Strata runtime without Paper API classes.
The `:examples:paper:jar` artifact is an external plugin consumer requiring Strata, not another runtime bundle.
Run `:runtime:remote:test :runtime:paper:test :examples:paper:check` for the transport, plugin ownership, and compiled-example checks; `:runtime:minecraft:test --tests '*MinecraftRemoteScreenTest'` compares reconstructed standard controls and tile output with the common Minecraft profile.
The corresponding Velocity artifacts are `:runtime:velocity:pluginJar` and `:examples:velocity:jar`.
Run `:runtime:velocity:check :examples:velocity:check` for authenticated routing, UI thread ownership, lifecycle, queue bounds, and the compiled proxy example.
These JVM tests do not constitute a loaded Paper/Velocity run or operating-system IME acceptance.
Paper/native acceptance uses matching game versions only; the [generated compatibility table](../reference/compatibility.md) records missing exact distributions separately from Fabric client targets.

Each versioned integration project verifies its exact adapter through development outputs and packaged production jars.
Fabric Client GameTest supplies controlled ticks, input, screenshots, and consistent flat-world settings on targets that provide its API.
Earlier targets use the standalone runner with the same fixed-seed flat world without structures or mob spawning.
Both coordinators run the same acceptance contracts.
The legacy viewport fixture requests both Minecraft's test dimensions and the real GLFW window size, then requires two matching native/window/render-target samples.
Run `:integration:minecraft-fabric-<version>:runClientGameTest` and `:integration:minecraft-fabric-<version>:runProductionClientGameTest` for the target being changed.
Every supported integration project's `check` requires both gates.
On Linux under Xvfb, export `SDL_VIDEO_FORCE_EGL=1` before running SDL clients so their sRGB framebuffer can be created through EGL.
Debian/Ubuntu environments also need the `libegl1` loader and `libegl-mesa0` implementation for Mesa rendering.
Xvfb's GLX cannot satisfy that visual requirement; the [SDL hint](https://wiki.libsdl.org/SDL3/SDL_HINT_VIDEO_FORCE_EGL) preserves the requested OpenGL context and sRGB attributes.
The Minecraft CI matrix and active release controller install these libraries and set the environment variable for their native verification.
Where provided, `runPublishedCoordinateClientGameTest` additionally checks externally resolved publications.
The [adapter process](../development/minecraft-versions.md) describes native boundaries and integration runner ownership.

The nonpublished `integration:minecraft-fabric-26.4`, `integration:minecraft-fabric-26.3`, `integration:minecraft-fabric-26.2`, and `integration:minecraft-fabric-26.1` modules compile the same neutral loaded-client suite against their exact game and Fabric API dependencies.
`./gradlew :integration:minecraft-fabric-26.3:runClientGameTest` fixes the viewport, GUI scale, locale, resource profile, and pointer state, then requires exact native-Screen, Fabric-adapter, and headless ARGB equality for the existing screen scenes before writing build-only evidence.
Its independent resource-font scenes additionally require exact native metrics, glyph texels, and layout, with final native image differences accepted only by the [font GPU evidence gate](../development/font-verification.md#acceptance-evidence); Fabric and headless output remain exact.

SDL acceptance temporarily lowers its native window minimum so the existing small viewports can be resized physically, and restores the original minimum before arming terminal verification.

All 26.3 and 26.4 development, production, published-coordinate, and manual IME launches explicitly set `-XX:StackShadowPages=32`, matching [Fabric's native stack requirement](https://github.com/FabricMC/fabric-loom/pull/1624) and the official client launch manifest while retaining the catalog-pinned Loom version.

Legacy automated screenshot suites also wait for the requested physical viewport to match GLFW, the native Window framebuffer, and the render target across client ticks.
This avoids assuming that an asynchronous OS resize completed when its request returned.
Native Canvas screenshot scenes use the test-owned `MinecraftCanvasFrameFence` to wait for a completed Fabric presentation event after their sampled baseline before reading the main framebuffer.
Client ticks alone do not establish this ordering.
The fence uses a bounded wait, and `FabricFrameObserver` rebinds when framework events are replaced after initialization or resize; production runtimes expose no frame counter or measurement hook.
Assertion receipts retain GUI scale, lease observations and externally observed completed-frame counts alongside the PNG.
Timeouts and screenshot failures report actual dimensions and do not crop, rescale, or weaken pixel assertions.

## Canvas backend and terminal checks

On 26.3 and 26.4, run the client task separately with `'-Pstrata.canvas.backend=opengl'` and `'-Pstrata.canvas.backend=vulkan'`.
Quote the dotted properties in PowerShell.
The runs write separate `minecraft-parity-opengl` and `minecraft-parity-vulkan` build directories.
A driver fallback fails the Vulkan test because the device backend must match the request.

| Scope | What it verifies |
| --- | --- |
| `strata.canvas.scope=full` (default) | The complete shared suite, including native reference screens, the component showcase, inventory click synchronization and Canvas |
| `'-Pstrata.canvas.scope=canvas-only'` | Canvas and its ordering with a server-seeded Slot. This scope skips the other screen, showcase and inventory scenarios. |
| `'-Pstrata.canvas.scope=terminal-only'` | Only the mixed portable/native queue and device shutdown. This diagnostic skips all feature scenes. |

Native Canvas scenes check fixed texture texels, a custom offscreen renderer, alpha, clipping, ordering, GUI scales, resize and lifecycle before comparing portable captures from the same generation.
Every scope preserves the pixel checks and uses the native GPU for native tests.

**Isolating a Canvas failure**

For example, `./gradlew :integration:minecraft-fabric-26.3:runClientGameTest '-Pstrata.canvas.backend=vulkan' '-Pstrata.canvas.scope=canvas-only'` runs the Canvas scenes plus capacity, queued consumption, native input reset, partial producer failure and Canvas/Slot ordering.
Look in `minecraft-canvas-parity-<backend>` for development results.
With the same properties, `runProductionClientGameTest` loads the packaged integration and runtime JARs and writes `minecraft-production-canvas-parity-<backend>`.

In Canvas-only mode, Vulkan keeps the SDL surface and swapchain extent stable while changing Minecraft's logical viewport, framebuffer dimensions, GUI scale and main render target.
This tests target resize and scale without physically resizing the OS window.
OpenGL resizes the native window and waits across client ticks for matching framebuffer and render-target dimensions.

Keep Canvas-only results separate from full-suite failures.
They cannot establish a full Vulkan pass or generate the component showcase.
Save the failing run's logs and comparison logs with the exact runtime and graphics configuration.
Hiding Canvas while keeping its runtime and mixins loaded cannot isolate the effect of removing the runtime or establish a driver fault.

**Checking shutdown**

Full and Canvas-only runs arm the same test observer after all selected cases succeed.
Terminal-only runs write `minecraft-canvas-terminal-<backend>` in development or `minecraft-production-canvas-terminal-<backend>` in production.
The shutdown check queues a native Canvas between portable background and foreground layers and leaves that GUI work unconsumed.
A fresh receipt for the invocation must show that the original shutdown returned, the queue was discarded and ownership counts for native targets, portable textures and renderers reached zero.
The 26.3 and 26.4 development, production, and published-coordinate runs write `strata-canvas-terminal.properties` beside their scope-specific parity evidence.
All three accept the explicit backend property and retain separate OpenGL and Vulkan evidence.
The terminal receipt records `suiteScope`, `verifiedChecks`, `excludedChecks`, and the actual `menuBackgroundBlurriness` option, which must remain unchanged between arming and entry into native shutdown after the harness restores the test viewport through its backend-owned path.
Gradle rejects a receipt from a different scope or invocation and validates the recorded blur option against Minecraft's supported range.
For 26.3 and 26.4 Vulkan runs, use the `runId` from the terminal receipt to find the write-once retirement and quota reports under `vulkan/<runId>/` in the same evidence directory.
These receipts prove the actual shutdown boundary, while the Minecraft-independent tests separately cover fences that remain unsignalled for arbitrarily many frames.

## Paper and Folia connection verification

The nonpublished `integration:paper` plugin owns the server assertions for an isolated real-player connection.
Its screen uses the compiled external component/modifier example and checks confirmed Japanese text, button activation, independent server updates, screen replacement, and a vanilla Slot pickup/restore transaction.
It also opens two HUDs and checks acknowledged Screen/HUD switches and Bukkit lifecycle events through the public Paper API.
The client fixture invokes native input callbacks and captures the rendered screens.
Confirmed-character injection does not establish operating-system IME composition acceptance.

Run `python integration/paper/run_acceptance.py 26.3 --java <compatible-java-executable>` from the repository after that version's ordinary client setup has recorded EULA acceptance.
The runner fetches exact-version metadata from Paper's official distribution service, verifies the server binary's SHA-256, builds the three plugin JARs, and starts a fresh world bound only to loopback.
The isolated offline fixture explicitly disables its whitelist so test players can connect regardless of version-specific defaults.
It runs development and packaged production clients and requires matching invocation IDs in both client and server receipts before writing `build/paper-acceptance/<version>/<run>/passed.json`.
The manifest, logs, receipt copies, and plugin hashes remain beside that result, and the runner stops only its owned server process on success or failure.
`--development-only` is a diagnostic subset and records only that task; it cannot establish production-JAR acceptance.
Add `--platform folia` with an exact version present in the official Folia distribution inventory to test the same plugin and clients on Folia.
Add `--minecart` to the Folia run to verify more than 64 blocks of mounted movement with screens open, including native text, button, extension, and inventory actions.
The Folia fixture moves the connected player 4096 blocks with `teleportAsync` while retaining caller-owned UI state.
It requires teleportation to retire the old native container, reopens the screen with the same state on the destination region, and verifies subsequent input, updates, and inventory round trips on the player's entity scheduler.
Its invocation-bound result and server manifest are stored under `build/folia-acceptance`.
The normal loaded suite still runs before the optional server fixture.
Native custom-payload probes and external connections use asynchronous delivery across world and connection lifetimes; the fixture instead awaits actual connection state, remote screen revisions, and authoritative container changes.
Framebuffer fences, protocol assertions, and container round-trip checks remain enabled in both development and production runs.
Versions without an exact official Paper distribution must retain separate client-transport evidence; a nearby Paper release cannot establish an exact-version pair.
Every loaded client suite also runs a native custom-payload fixture against its exact integrated server.
It checks server-confirmed text and actions, applied-revision acknowledgements, visible updates, a registered native Canvas renderer with literal framebuffer texels and retained attachment ownership, and terminal renderer release.
Its `native-remote.properties` receipt and screenshot are client-transport evidence and remain distinct from the real Paper runner's receipts.

## Velocity connection verification

Run `python integration/velocity/run_acceptance.py <minecraft-version> --java <paper-java-executable> --proxy-java <velocity-java-executable>` after the target's ordinary EULA setup.
The runner resolves the Velocity version from the catalog, verifies both official distribution checksums, and starts a fresh loopback proxy with two isolated Paper worlds.
The native client first completes Paper's input, extension, and Slot assertions through the proxy.
It then submits Japanese text and activation to a proxy-owned screen, switches backends through Velocity's native connection API, and opens a new proxy screen after the previous screen has closed.
A second input/activation transaction and another complete Paper transaction on the new backend establish continued proxy capabilities and fresh backend discovery.
The proxy then verifies a HUD's opening, Screen/HUD switches, and closure through actual asynchronous Velocity events, queuing live session access on the UI thread.
Both development and production clients must produce current invocation-bound evidence alongside all three server receipts before `build/velocity-acceptance/<version>/<run>/passed.json` is written.
`--development-only` is a diagnostic subset.
The runner records plugin hashes and stops only the processes it owns on every exit.
The nonpublished `integration:velocity` plugin uses public Strata and Velocity APIs; ordinary clients and plugins never start its test commands automatically.

## Manual OS IME verification

Use `:integration:minecraft-fabric-26.3:runManualIme` to open the isolated native editor with normal OS keyboard callbacks.
This opt-in task is separate from `check` and from Fabric Client GameTest, whose `InputConstantsMixin` deliberately prevents native keyboard and mouse callback installation.
Do not treat a synthetic PreeditEvent or Fabric TestInput result as proof of operating-system composition.
The normal run has its own build directory and must not connect to a multiplayer server.
After any first-run accessibility page, the fixture opens from the title screen.

1. Use the installed Japanese IME to type `nihongo`.
2. Leave the composition and candidate window active while the update label advances.
3. Convert and confirm `日本語`, then press Enter to insert a newline.
4. Check the caret, candidate selection and text visually before selecting Finish test.

If the converted phrase or newline is missing, the fixture explains the missing input and keeps the editor open for correction.
The task requires a fresh invocation-specific `manual-ime-evidence/manual-os-ime.txt` receipt with the converted phrase, newline, stable input-node identity, and concurrent label updates.
A closed window or an old receipt cannot pass this task.
The receipt confirms the input and retained nodes.
Only the operator can verify that the candidate window and preedit stayed active.

For the same acceptance across a real Paper connection, run `python integration/paper/run_acceptance.py 26.3 --java <compatible-java-executable> --manual-ime`.
The normal-client Paper IME fixture supports 26.2, 26.3, and 26.4 through the same shared scenario.
This opens a normal client against the runner's isolated exact-version server and automatically opens its remote multiline editor.
The manual fixture uses peaceful difficulty so hostile mobs cannot interrupt composition during a long observation.
Follow the same conversion, candidate continuity, and newline checks while Paper sends periodic label revisions, then select Finish test.
The runner requires fresh matching `manual-client.properties` and `manual-server.properties` receipts, including retained client nodes and server-confirmed input.
The operator must separately confirm candidate/preedit continuity; the receipts do not observe the operating system's candidate window.

## Documentation and benchmarks

[Documentation maintenance](documentation.md) lists the focused link, compiled-example, generation, and freshness checks.
Run `./gradlew :integration:docs:generateReadmeDemo --no-configure-on-demand` to regenerate the README GIF, or `./gradlew :integration:docs:checkReadmeDemo --no-configure-on-demand` to verify it without modifying tracked files.
The [README demo generation contract](documentation.md#readme-code-and-screen-demo) describes its compiled examples, resource inputs, and validation.
Run `./gradlew :quality:benchmarks:jmh` for temporary measurements, then apply the [performance review contract](../development/performance.md).
Test, coverage, native evidence, and benchmark reports belong under their module build directories and must be recreated for the revision being reviewed.

# Continuous integration

CI selects [verification tasks](build.md) from the files changed in a pull request.
To investigate a run, start with [job selection](#changes-and-job-selection), [Qodana's analysis scope](#qodana-model) or [status checks](#waiting-for-ci).
For workflow edits, run the [controller regression checks](#controller-regression-checks).
The [release workflow](release.md) handles external publication.

CI scripts require Python 3.11 or newer for standard-library TOML parsing.
The Java setup action and Qodana bootstrap read their ordinary and frozen paired toolchains from the same catalog reader.

SonarQube Cloud uses [automatic analysis](https://docs.sonarsource.com/sonarqube-cloud/analyzing-source-code/automatic-analysis/) with repository settings in `.sonarcloud.properties`.
Copy-paste detection excludes the explicit list of generated per-component overload and JVM binary bridge files in `.sonarcloud.properties`.
`:api:checkStateComponentOverloads` verifies those overloads against the maintained component declarations.
Rule analysis still includes the generated files; handwritten declarations and runtime code remain subject to duplication checks.

## Build configuration and concurrency

The typed Minecraft target matrix owns versions, toolchains, distributions, paired projects, and linked Dokka sources.
It derives task selection, artifact coordinates, sequencing, and runtime Java compatibility.
`verifyMinecraftFabricTargetMatrix` rejects missing owners.

Configuration on demand is off by default because the Kotlin/JS workspace and dependency lock require all JavaScript projects.
The [combined release checks](release.md#non-publishing-qualification) explicitly select every browser project when using configuration on demand.
Web-only checks use `-Pstrata.webOnly=true` to include the JavaScript and Wasm browser targets and their JVM parity dependencies without loading Minecraft adapters.
The browser matrix selects fully qualified module tasks including `check`, `jsTest` and `wasmJsTest`.
Release publication and coverage aggregation use the complete build.
An invocation containing only `:ciMinecraftCheck` includes the Minecraft versions selected by `strata.minecraftVersions` and omits the documentation project.
Adding `:integration:docs:checkMinecraftShowcaseParity` retains that project for the native showcase comparison without loading other Minecraft versions.
The full documentation job and development Pages generation include every runtime for Dokka and only the integration project supplying their assets.
Reader link and Skill checks configure projects on demand and inspect the versioned build files directly without loading Loom.
Reader documentation checks use the same project scope, selecting the asset owner from the checked documentation build through the existing Minecraft planner.
All runtime sources remain available for the shared-source and Skill consistency checks.
Paired dedicated Fabric acceptance launches select their exact target from the requested integration task and invocation identity.
Other task combinations retain the complete project inventory.
Integration projects evaluate their paired runtime before reading compiled output; documentation launchers inherit dependencies from their runtime classpath.
Full verification selects every required target through task dependencies.

Shared Gradle services limit how much native work can run at once.

| Work | Reason |
| --- | --- |
| Selected Loom asset preparation | Protect the shared asset cache; all selected assets precede clients. |
| Client launches | `strata.minecraftClientParallelism=auto` is the default; resource admission adapts during execution. A positive integer selects a fixed ceiling. |
| Clients belonging to the same Minecraft version | Keep development, production and published-coordinate runs exclusive within their target. |
| Official-mapping `remapJar` | Bound concurrent mapped-game graphs on hosted runners. |

**Automatic client scheduling**

Before each launch and while waiting, the scheduler checks free physical RAM and system CPU load.
Task completion wakes waiting clients.
If capacity falls, the scheduler delays new launches and lets running tests finish.

- The CPU ceiling uses half the available processors and leaves one Gradle worker for prerequisites.
  Machines with enough resources can run more than two clients.
- The memory estimate reserves 2 GiB for the desktop and unallocated Gradle heap, then budgets each client's maximum heap plus 1 GiB of native memory.
  It does not measure resident or GPU memory.
  When free memory is unknown or below that estimate, the scheduler still permits one client, which may exceed the host's available RAM.
- A waiting client times out after five minutes without a running client finishing.
  Only a client completion resets this timer, so a healthy queue can run longer and unrelated Gradle tasks cannot mask a stall.

**Choosing a heap size and worker count**

Automatic clients default to a 1 GiB maximum Java heap.
`-Pstrata.minecraftClientHeap=2g` or another positive JVM heap size changes both the JVM limit and the scheduler's estimate.
Use enough workers to make parallelism possible, for example `./gradlew check --max-workers=8`.
For a fixed correctness ceiling, use `-Pstrata.minecraftClientParallelism=4 --max-workers=6`; this explicitly bypasses resource adaptation.
Fixed parallel clients default to a 2 GiB heap; fixed serial execution retains the existing heap unless explicitly supplied.
Each client retains its own target's disposable run directory and image output; browser tests and web demonstration generation wait for selected clients in parallel mode.
Frame fences, pixel, input and resource assertions remain enabled.
Run separate versioned targets in one invocation to avoid concurrent Gradle writes to the checkout.

Performance collection is serial and runs without other builds or clients on the same machine.
`strata.performance.nativeOutput` disables automatic admission and forces serial execution without changing the existing performance heap.
Combining that property with an explicitly fixed parallel ceiling fails during configuration.
Passing correctness checks in parallel does not establish controlled performance evidence.

Client tasks seed disposable project-build run directories after cleanup, disabling accessibility onboarding, tutorials, narration, sound, and pausing when the test window loses focus.
The Canvas/Slot oracle temporarily hides the HUD and restores it even on failure, preventing late tutorial/recipe toasts from covering pixels.
Ordinary client launches and personal settings are unaffected; frame fences and pixel assertions remain enabled.

## Changes and job selection

Heavy checks run on pull requests.
Merging a PR does not repeat JVM or Qodana verification.
For a manual full run, use `workflow_dispatch` with an empty `paired_manifest` and leave the client and rehearsal inputs at their defaults.
Setting `rehearsal_source_commit` selects a separate [release rehearsal](release.md#non-publishing-qualification) that must pass its own checks and cannot publish.

Both PR planners fetch commit and tree history for the merge base and changed paths, with file contents only for the checkout.
Job selection and Qodana use the same diff and select full verification when the two commits have no common ancestor or multiple best merge bases.
Manual performance collection keeps full history, including historical file contents.
The always-running planner and `CI result` job distinguish planned skips from failures, cancellation, and unexpected skipped checks.
Planning prepares Java and Gradle only when native-only changes need the configured shared-source ownership model; other inputs are selected with Python alone.

| Changed input | Selected work |
| --- | --- |
| Publication tools or workflows | Syntax, controller behavior fixtures, and isolated publication-tool compilation |
| [Central module list](../../release/central-modules.txt) | Publication inventory, JVM checks and coverage, and workflow fixtures |
| Workflow linter script and tool configuration | Workflow checks including the linter rejection fixtures |
| Build-logic tests/resources | Included build checks, workflow fixtures and native build-logic Qodana |
| Native build-logic analysis workflow or profile | Workflow fixtures and native build-logic Qodana |
| Paper and Velocity main Kotlin sources | JVM checks including both server integrations, product Qodana, documentation and its showcase client |
| Private JVM Kotlin test or JMH sources, or the Qodana IDEA model | JVM tests and coverage, workflow fixtures, and product Qodana |
| API integration Kotlin tests | JVM checks, coverage, reader links, Skill consistency and product Qodana |
| Scoped JVM fixture collection verifier | JVM checks and coverage, workflow fixtures |
| Client graphics setup scripts or the dedicated Fabric server controller | Workflow fixtures and all Minecraft targets, including the dedicated server exchange |
| Paired performance controller Python | Workflow behavior fixtures and compiled JVM/native boundary qualification |
| API/core/testkit common Kotlin tests | JVM checks and coverage, workflow fixtures, Web verification, and product Qodana |
| API/core browser Kotlin sources and testkit JS sources | JVM checks and coverage, workflow fixtures, and Web verification |
| Root Markdown documents, prose and links | Reader links, Skill consistency and a VitePress build |
| VitePress configuration, site dependencies, documentation generators, examples, images or Dokka | Compiled examples, generated outputs and the combined Pages site |
| One Minecraft runtime or shared source | Every version using that source |
| API, common runtime, or build-wide settings | Common checks and all affected runtimes |
| Web or Karma configuration | Linux unit/demo checks and Windows browser parity |
| Unrecognized input | Full verification |

**When a change selects extra jobs**

The planner combines the jobs required by every changed path, regardless of path order.
Native helpers, native compiler inputs, mixed runtime changes and manual full CI follow their usual plans.

- **Paper and Velocity.** JVM checks cover the APIs, runtimes, examples, integration plugins and shared server performance code.
  The common job runs both integration plugins' unit tests and shared performance tests without starting servers.
  Main Kotlin changes also select documentation and the showcase client.
  Every Minecraft client compiles the Paper example's separate shared source set, so changes there select every version.
- **Test and benchmark sources.** Only the owning JVM checks consume private JVM tests and JMH sources, including Paper/Folia and Velocity runtime tests.
  JVM-only tests in the performance testkit, both Detekt rule modules and the component benchmarks also receive product analysis.
  API integration tests trigger link and Skill checks because the documentation links to their sources.
  Put shared helpers in the declared shared roots.
  The core, Web and loaded-client tests all consume the shared benchmark fixtures and workloads.
- **Browser sources.** In the API, core and performance testkit, browser sources and common tests select JVM and Web verification, including ABI and static checks, without loading clients or generating full documentation.
  The product JVM model imports common and JVM Kotlin roots.
  It excludes `jsMain/kotlin` and `jsTest/kotlin` in those modules, the Web runtime, examples and integration.
  It also excludes shared Web and Wasm sources in the API, core and Web runtime.
  Changes confined to Kotlin files in these browser roots run the compiler, lint and Web checks without product Qodana.
  Common tests, JVM sources and mixed changes still select analysis.
  Resources and unknown roots can trigger more jobs because fixtures such as fonts are also browser inputs.
- **Build logic.** Changes confined to build-logic tests or the IDEA analysis model skip loaded clients, Web, documentation generation and compiled performance qualification.
  Production build logic and shared build settings trigger full verification.
  Private build-logic tests and their analysis configuration select only the standalone native scan.
  Product-only changes select only the product scan.
  Both builds compile the shared pacing tests, which require both scans and the included build's tests.

Other native source changes select the configured Minecraft consumers and [product analysis in every affected compiler view](#qodana-model).
Changes to the product analysis workflow, build-wide inputs, unrecognized inputs, manual full runs and explicit analysis source references require both scans.
The always-running Qodana result job requires each selected scan to succeed and each unselected scan to skip.

**Shared sources and the Minecraft matrix**

`writeCiSourceModel` exports the configured Minecraft runtime and integration roots alongside the documentation and Web integration source roots.
A shared scenario compiled by the Web integration selects the browser matrix in addition to its native targets, including when a JVM-only change is present.
Shared-source selection uses that output; deletions and both sides of renames participate in the diff.
Changes under a shared documentation source root also select documentation verification, including removed files; this conservatively includes files filtered out by that source set.
The planner creates one matrix job per selected Minecraft version in numeric order, with fail-fast disabled.
GitHub runs these jobs independently within the available runner concurrency, and a failed version can be retried separately.
The full documentation job assembles VitePress, Dokka and the browser demos, checks links between them and uploads the `documentation-site` artifact.
For prose alone, the smaller job [builds the guides](documentation.md#preview-the-guides) without generating the API and demos.
Only the native showcase comparison and its CPU reference rendering stay with the Minecraft job producing that evidence; the documentation job does not repeat either check or start a game.
An explicitly empty Minecraft selection admits only the documentation asset owner when full documentation is requested.

**JVM coverage, publication inventory and build logic**

The common JVM job runs tests, Kover verification and both reports in one Gradle invocation.
It configures projects on demand, including every runtime declared by the coverage inventory.
A parallel job runs the root and component benchmark checks with all adapters configured.
Its published host inventory requires every compiler ABI check and reads the actual registered verification tasks on all physical hosts.
When both common jobs run, the coverage, Web and Minecraft runners leave the compiler ABI checks to this inventory.
The coverage runner also verifies each covered Minecraft runtime alongside its fresh JVM tests.
Web and Minecraft checks keep their own ABI and test tasks when a scoped plan omits the common jobs.
The included build runs its own complete `check` in parallel with product checks, including TestKit functional tests, plugin validation, lint and ABI verification.
The standalone CI jobs run up to two test classes at a time, each in its own worker so that the associated TestKit daemons terminate when the class finishes.
The result gate requires the JVM and publication inventory jobs for every common plan.
It selects the included build independently for build logic, Gradle project scripts, external TestKit inputs and shared pacing tests.
A full plan always requires all three jobs.

**Paired measurements on Windows**

The complete compiled fixture keeps every paired sample on one Windows host.
When the qualification uses the same frozen checkout for both sides and the fixture, one invocation prepares their identical inputs.
Only this preparation can reuse Gradle compilation outputs.
Admission, preflight, collection, comparison and ordinary paired invocations disable the task output cache.
Every invocation disables the configuration cache.
Each side retains separate archive bindings, admission, preflight and collection.
After fixture preparation, only the single-use Gradle daemons in this qualification use first-tier compilation to limit startup work.
Qualification checks the actual JVM arguments for every process, including the benchmark forks.
Ordinary paired measurement manifests keep their original JVM profiles.
Two other Windows jobs verify rejection of missing controls, altered inputs and controller failures.
The shorter controller-failure job also checks resource refusal and terminal cleanup.
`CI result` requires all three jobs.

**Browser checks and screenshots**

The browser matrix uses the Web project model from [build verification](build.md), avoiding unrelated versioned runtime configuration.
Linux tests the API, core and Web runtime on both Kotlin/JS and Kotlin/Wasm and the performance testkit on Kotlin/JS.
One Gradle invocation runs those tests and the browser integration checks using separate JavaScript and Wasm npm workspaces.
Windows runs the platform-specific browser integration checks.
The documentation job captures demo screenshots when selected.
Otherwise a Web change runs a separate screenshot job that configures the complete JavaScript workspace and demo tasks on demand.

### Dependency caches and preparation

Gradle dependency caches may be saved and restored inside PRs, subject to GitHub's branch/ref isolation.
When a plan includes publication checks and multiple clients, the planner checks for an available dependency snapshot without downloading it.
If the inventory cache misses, JVM jobs can read an exact dependency snapshot from the unsigned release plan.
An exact plan avoids storing the same modules again under the inventory key.
When neither snapshot is available, one runner configures the publication inventory with a Gradle dry run and resolves shared tools.
The client matrix, publication checks and workflow checks start together after this setup, or immediately with a usable snapshot.
This keeps the standalone release tool compilation from fetching the Kotlin DSL and Hangar plugins while the producer is still resolving them.
Clients can use an older compatible inventory while the publication checks prepare a missing exact snapshot.
The result gate requires publication checks for every common plan and separately verifies whether dependency setup ran as planned.

**What goes into the dependency snapshot**

The publication inventory and release planner resolve dependencies that a dry run alone would miss.

| Consumer | Dependencies |
| --- | --- |
| Internal rules project | Shared Kotlin compiler, Detekt, ktlint, Kover and test libraries |
| Dokka | Aggregate HTML configuration, including the versioning and all-modules plugins. Javadoc tools resolve separately because their workers use a different Kotlin runtime. |
| Complete IDE models | Playwright libraries |
| Tests | Compile and runtime dependencies for server APIs, internal Detekt rules and each game test, plus the common Minecraft test compilation |
| Loom remapping | Original game libraries resolved separately from tests that can select newer versions. The Kotlin standard library and JVM metadata use the product's catalog version even if restored mods let Loom skip remapping. |
| Integration projects with remapping | Intermediary archive for the declared Minecraft dependency, so a fresh or interrupted setup can rebuild extracted mappings from the snapshot |

TestKit can reuse the common coroutine metadata and versioned font runtimes from the same snapshot in its isolated builds.
The component benchmark runtime supplies the JMH tools, including the compile-only dependency of the performance testkit, and the Kotlin test adapters.
The Web runtime's test classpaths supply the Kotlin/JS and Kotlin/Wasm libraries for browser checks.
The documentation build also uses the JavaScript workspace.
Only cache warm-up tolerates missing dependencies.
Every compilation, check and test must resolve its full classpath.

**Cache keys and fallback**

Ordinary Minecraft jobs can reuse this cache even when their Gradle user home came from an analysis job that did not need the lint tools.
The cache key follows the runner platform, catalog, wrapper and build configuration.
The producer needs an exact dependency snapshot or seeds a new one.
Source discovery, JVM checks and fixtures, Minecraft, documentation and analysis can fall back to an older read-only snapshot on the same platform.
Standalone build-logic checks, native analysis and the publication tool compilation reuse the snapshot for the same Kotlin DSL plugins as the root build.
The producer resolves the Hangar plugin in isolation as well, since other plugins in the root build select newer transitive libraries than the standalone release tools use.

Release verification and preparation first look for an exact inventory snapshot visible to the workflow ref.
If absent, they can read a separate snapshot of the same build's planned dependencies.
Only the unsigned planner seeds that fallback after a successful dry run, so cold shards share the resolved plugins without competing for Maven Central.
A plan snapshot never counts as a complete inventory hit.
On a cold ref the planner can also seed Gradle's wrapper, transforms and compiled build logic for the verification jobs.
It excludes Loom and the separately saved modules.
Verification shards and preparation always use the Gradle cache in read-only mode.
The full planner, publication inventory, full fallback and preparation job also restore remapped Loom inputs when the complete model key matches.
Signing still requires the gate and a fresh, empty Maven repository.

The inventory, coverage and documentation jobs refresh build intermediates through Gradle's setup action, excluding the separately stored dependency and Loom directories.
Release analysis can read the same plan snapshot on subsequent runs.
Product analysis excludes Gradle's dependency directory when it restores a shared snapshot or expects the PR inventory or partitioned release planner to save one.
The Linux Web job caches compiled outputs and lets the publication inventory store the shared dependencies.
When the inventory is absent, the Web job also caches its own dependencies and runs its compiler ABI checks.
This leaves room for compiled outputs, the Gradle wrapper and analysis indexes.
Missing dependencies still resolve through the normal writable Gradle cache.
Gradle may reuse cacheable Dokka module output while the staging checks still validate the staged layout, links and revision from this checkout.
On GitHub Actions, the short-lived Dokka workers in subprojects use first-tier compilation.
The full site generator, Gradle daemon and product code retain their usual JVM settings.

**Native and browser dependencies on Linux**

The client and release jobs install EGL and any selected software Vulkan packages in one pass.
Individual client jobs and Minecraft release shards overlap this installation with Java setup and cache restoration.
They require its original exit status before querying the device or starting Gradle verification.
Installation is limited to ten minutes including forced cleanup, and a missing status fails the job.
On runners with Ubuntu's archive file they limit APT to that file for these requests, so an unrelated package source cannot block client setup.
Hosted Linux clients allow 40 seconds for APT to download the native packages before installation.
Only a timeout during this download allows another transfer attempt during installation.
Other download failures stop the job.
On hosted Linux runners with the standard Azure mirror list, release verification first asks the product's resolved Playwright CLI which system packages are missing for Chromium, Firefox and WebKit.
APT gets 40 seconds to download those packages using its existing Ubuntu index.
A successful preload replaces the mirror probes.
After a timeout, only the alternate mirror is sampled and both archive sections must respond before switching.
The mandatory Playwright installation still updates the index, resolves the current packages and installs all three browsers, even if the preload failed.
The transfer limit never interrupts unpacking or configuration.

When preloading is unavailable, including in jobs that resolve Playwright later, compare the Azure and Ubuntu archive mirrors before installation.
Each mirror serves a 1 MiB sample from both `main` and `universe`, with all four requests running concurrently under a three-second timeout each.
The Ubuntu HTTPS archive must complete both samples to qualify.
It takes priority if its slower sample beats Azure's slower sample or either Azure request fails.
A missing local package path, a tie or two incomplete results leave the runner defaults in place.
After a native download timeout, only the alternate graphics package source is tested.
All samples are discarded and APT still resolves, downloads and verifies the packages.
The other mirrors remain available for fallback.

**Retries after a transfer failure**

PR Gradle checks, including Qodana's standalone wrapper preparation and complete model generation, may retry a throttled Maven Central read or an interrupted Loom transfer once after 60 seconds.
A retry after task execution requires only throttled dependency reads, including Kotlin classpath snapshot transforms, or a single interrupted Loom progress operation in the matching client asset task.
The asset case requires the Mojang object URL and a hash matching its directory.
A compiler or test failure alongside a transient read blocks the retry.
Outside PRs, ordinary Gradle checks, model setup, Pages generation and release verification permit that retry only before product tasks start.
The original logs are retained, and compilation, verification and checksum failures remain terminal.

**Gradle state and Loom archives**

One product analysis job saves reusable Gradle state for the next analysis.
The Linux browser runner saves its own Web build state and skips the analysis cache, which lacks browser dependencies.
Workflow fixtures, demo screenshots and individual Minecraft jobs keep the Gradle user home read-only in CI.
Complete Loom builds share a separate cache for the client, server and merged JARs.
It follows the OS, catalog, wrapper and runtime target builds.
When a PR runs the published API inventory, that job saves a missing distribution archive in parallel with analysis.
The product analysis build owns the save when the PR has no inventory.
Standalone full analysis, release analysis and development Pages builds can also save a missing archive.
Complete builds store distribution and mapped JARs in separate Zstandard archives with long-distance matching.
The distribution archive groups server versions together and pairs each client with its merged JAR.
The mapped archive groups the intermediary, named and processed JARs by game version.
Restoration stages regular JARs with validated names and checks the full compressed stream before installing them.
Version-specific checks avoid downloading archives for unrelated targets.

Client jobs share only the content-addressed files under `assets/objects`.
The asset indexes on either side of Minecraft 1.21.2 have little overlap, so the newest client on each side seeds a separate cache after a successful check.
A selected client restores one shared set and full release verification can read both.
Only after a complete shared cache hit, a successful job saves the additional objects downloaded for its version or the full check.
Subsequent jobs verify the object hashes before applying this smaller cache and never overwrite existing files.
Loom still retrieves the selected client's index, verifies every object's hash and downloads absent or invalid files.

Loom project caches use the OS, selected projects and build-model hash.
Complete and documentation jobs restore the shared mappings and mapped Minecraft JARs with the project inputs so that Loom can reuse both stages of the remap.
Only these jobs share the expanded archive, and any permitted fallback must use the same version catalog.
Individual client jobs cache only the remapped mods for the selected version and skip saving when the build produced none.
Loom rebuilds the processed game JARs for that client, leaving more cache space for compiler outputs, the complete model and IDE indexes.
A producer of the complete archive skips saving if any named or processed JAR differs from its backup or lacks one.
Restoration for Gradle builds recreates an independent copy for each of these JARs, leaving intermediary JARs without backups.
Full documentation and development Pages builds use the same Loom ownership, input hash and cache namespace.
Source discovery, the published API inventory and documentation reuse Qodana's complete Loom inputs for the same build model.
Documentation builds include every versioned runtime.
They save a separate cache only on a cold documentation run without product analysis, and full Qodana preparation can use that cache as a fallback.
Gradle prepares missing integration inputs before analysis, and the complete cache is saved only after model and report verification succeeds.

**Evidence for the selected revision**

Cache only dependencies and build intermediates.
Recreate test worlds, screenshots, parity receipts and reports for each revision.
Dedicated Fabric servers unpack bundled runtime inputs into task-specific temporary directories and save fresh receipts, logs, settings and worlds for the invocation.
Aggregate Kover HTML and XML reports run after the JVM tests with build-cache reads and writes disabled.

Each ordinary PR or full-CI Minecraft matrix job also runs `integration/fabric/run_acceptance.py` against a fresh loopback Fabric server using the production runtime and test Mod archives.
This additional client runs only the dedicated exchange after the full development and production clients have passed.
When Loom has already fetched the original bundled server and its Mojang metadata, the controller checks the version, size and SHA-1 and stages an independent copy for Fabric Installer.
Missing inputs leave the installer in charge of downloading the server, while mismatched inputs stop the run before launch.
The server task can reuse the Gradle daemon from those checks while the concurrent client uses a separate single-use process.
The server JVM, settings, world and receipts are new for every invocation.
The client confirms server-owned input, visible revisions and two independent connections.
The server confirms both closures and clean shutdown.
Targets with a Canvas shutdown receipt use the terminal scope for this extra client and keep both full-suite receipts intact.
Fresh logs and receipts are uploaded separately from build caches.

### Select loaded clients manually

For loaded client verification alone, dispatch `jvm.yml` with `minecraft_versions` as comma-separated exact paired targets, `minecraft_backend` as `opengl` or `vulkan`, and `subject_ref` as the full lowercase public commit SHA in this repository.
The planner binds the selected target directories to the immutable subject.
Before client tasks execute, the driver's Gradle init script checks that the subject's execution graph includes both enabled client tasks with the requested backend and full-suite inputs.
Admission reads configured tasks rather than Kotlin script text, so build-script formatting and indirect task dependencies do not affect it.
This manual route disables configuration caching so admission runs for every invocation; ordinary CI commands retain their existing cache settings.
Both `runClientGameTest` and `runProductionClientGameTest` run with `strata.canvas.scope=full`, retaining their pixel, input, lifecycle, terminal, and resource gates.
The shared driver is independent of the subject revision, so an older open PR can be verified without copying workflow changes into it.
The loaded-client artifact includes source/tree identity, a source-archive digest, built JAR digests and native origins, complete parity outputs, and the Gradle log, including failures.
Vulkan jobs install Mesa's software driver and record actual device capabilities; these are correctness results for that environment and make no hardware GPU performance claim.
An unavailable backend or incomplete suite remains a failed gate.
Selected client verification cannot be combined with `paired_manifest`; leaving the client inputs at their defaults preserves manual full CI and ordinary PR selection.
A signed release's prepared artifacts are immutable publication inputs, as defined in [release publication](release.md).
Superseded JVM and Qodana runs on the same ref are cancelled.

## Qodana model

Qodana runs for PRs changing analyzed code or analysis configuration, manual full runs, and first release preparation.
It uses its recommended JVM profile without a baseline and receives every catalog-declared Java toolchain.
One runner prepares and verifies the complete product model and enforces a zero-problem threshold.
For PRs, `gradle/prepare-qodana-changes.py` compares the head with its unique merge base and selects entire changed files, including every filtered copy that Gradle compiles in a shared source view.
Changing a subproject build script selects its compiler inputs.
A removal or move selects the surviving files in the old source root as well.
The selector passes the head revision's [changed-file list](https://github.com/JetBrains/qodana-cli/blob/main/internal/platform/git/git_changes.go) directly to Qodana's [scoped analysis](https://github.com/JetBrains/qodana-cli/blob/main/internal/core/corescan/context_changes.go).
Each entry covers the whole file so the zero-problem gate applies beyond the individual edited lines.
The workflow supplies the incremental coverage mode used by Qodana's final analysis stage and keeps JVM coverage under Kover.
This keeps the full classpath and avoids a second checkout and bootstrap for the base revision.
The workflow recomputes the selection after analysis, requires positive inspection counts in every selected source directory and checks the set of active compiler views.
Directory counts establish activity at that granularity only.

A missing or ambiguous merge base, a removed source with no surviving owner or a selection without Kotlin compiler inputs triggers a full product scan.
A mixed PR that changes global configuration and Kotlin code still inspects the selected paths.
Findings in unchanged consumers can surface during manual and release verification, which always inspect the full product.
The product scan lifts the recommended profile's default test-source exclusion so imported test roots receive the same configured inspections.

**Product and build-logic imports**

The workflow selects `qodana-jvm-community` in native mode so analysis can use the installed toolchains and restored Gradle user home.
The included `build-logic` build also receives a standalone native Gradle import, covering its production and test sources, resources, and linked game-independent pacing tests with their actual dependencies.
This scan lifts the recommended profile's default test-source exclusion while preserving test source roles and dependencies.
Its wrapper is generated with the selected source's checked-in root wrapper, so the analysis uses the build's Gradle distribution without another version pin.
The analysis controller supplies the inspection profile even when a selected historical revision predates that configuration; Java toolchains and imported sources still come from the selected product checkout.
The `native-build-logic-analysis` artifact retains the imported model, inspection logs, and SARIF from this independent zero-problem scan.

**Compiler inputs and SDKs**

One `--no-daemon` Gradle invocation compiles the inventory's JVM source sets, `gametestClasses` and `jmhClasses` for every discovered JMH project.
It assembles the five plain common JARs Loom needs for nested libraries and generates the IDEA model and declaration inventory.
The inventory already depends on JVM outputs, so this invocation omits the unqualified `classes` task that also schedules JavaScript compilation.
Its JVM exits before analysis.
The declaration export validates each JVM owner's configured toolchain against all of its Kotlin and Java compilation tasks, and the analysis module binds to that compiler SDK independently of the bytecode target or analysis JVM.
The bootstrap registers the SDK's actual JRT modules in a disposable IDE configuration; verification checks the generated table, imported SDKs and each module binding against the fresh declarations.
The root project and source-free modules reuse a registered compiler SDK matching the project Java version when available.
This avoids downloading and indexing an additional runtime during import.
Every declared compiler SDK still requires one unchanged table entry and its original module bindings.
The verifier expands the IDE’s `$USER_HOME$` prefix for SDK installations and JRT roots before comparing them with Gradle.
On Windows it accepts native drive paths for binary libraries in `Modules.json` and keeps the generated IDEA URLs and source paths subject to their original checks.
API/core use their `jvmJar` tasks, and multiplatform JVM modules expose common and JVM production/test roots with their real JVM classpaths.
Production common source sets retain separate analysis modules and their configured `dependsOn` relationships; JVM main and test compilations each retain their own module.
Each common source-set fragment uses the owning JVM main compilation's platform, binary libraries and project dependencies, with the original compile/runtime scopes and no test dependencies.
Qodana covers the JVM view.
Detekt, the Kotlin/JS and Kotlin/Wasm compilers and browser tests check the browser sources.
Detekt reads each project's declared Kotlin source sets, including shared roots and compiled documentation examples.

**Shared roots and source views**

Each versioned native integration links exactly one canonical component `TestSource` from the component benchmark corpus.
The verifier admits only that exact shared root for native consumers and retains the benchmark module's ordinary ownership; missing, duplicated, misclassified or broader roots fail verification.
Each module retains its actual compiler's selected inputs, dependencies and Kotlin identity.
Shared or filtered source roots use byte-identical per-module views under `qodana-analysis-sources/`, while the declaration inventory retains the authoritative original paths and hashes.
Each execution recreates that owned directory, copies exactly the compiler-selected files and records the current revision in `build/qodana/source-views.json`.
These analysis inputs are never published or committed and must remain outside Git and IDEA exclusions; Qodana's recommended profile ignores Git-ignored paths even when they remain registered as source roots.
Completeness verification rejects hidden inputs, stale provenance, changed bytes, missing or extra files, collapsed contexts and tracked generated views.
Source and compiled-library roots use resolved file URLs without directory suffixes, and declared output directories that were never produced are omitted from libraries.
A module's compiled outputs remain acceptance evidence and are omitted from its own library entries.
No synthetic fallback library or cross-variant friend relationship substitutes for a compiler's own sources.
Analysis failures and error notifications fail completeness verification even when the inspection finding count is zero.
Every SARIF run must identify the selected revision and explicitly record successful analysis invocations.
The verifier also requires resolved Kotlin source owners and recorded Kotlin inspection work; matching exported metadata alone is insufficient.
Kotlin facets retain the owning JVM compilation's module name, explicit API mode, bytecode target and friend paths; common fragments identify their source set and declared refinement edges.
`UnusedSymbol` and `RedundantVisibilityModifier` remain enabled without path exclusions; Mixin annotations identify framework entry points.

**Checking the imported model**

Bootstrap disables configuration on demand and sets `strata.completeIdeaModel` plus `fabric.loom.ci`.
The latter preserves mapped binaries without optional source remapping.
The explicit `qodanaKotlinModel` task suppresses optional dependency source and Javadoc downloads for this disposable model.
Regular IDE imports retain their defaults, and analysis still uses all declared compiler roots, binary libraries and SDKs.
The generated IDEA model assigns linked source roots, compiler classpaths, and language levels to each compilation; `rootJavaProjects` opens that model directly.
Bootstrap may replace its disposable `.idea`/`*.iml` outputs between revisions.
Module registration and project SDK validation read XML structure rather than attribute order or line layout.
The workflow validates every discovered owner so an incomplete import cannot pass through exclusions.
Production, ordinary tests, GameTests, benchmarks, and compiled documentation examples have separate modules derived from their actual source sets.
Each module retains its own compile/runtime dependencies, Kotlin compiler identity, and friend paths; test modules identify their production owner through IDEA's test-module metadata.
A dependency on another project's production module cannot expose that project's test stubs.
Shared physical roots retain distinct compiler-selected views for every compilation that consumes them, including roots compiled as both production and auxiliary input.
Isolated Gradle compilations and `checkStrataSkillExampleClasspath` also enforce API-only skill dependencies.

`qodanaDeclarationInventory` uses Gradle's configured plugins and source sets to identify each owner independently of IML and Qodana JSON.
It records module identities, Java requirements, source and resource declarations, files and hashes, and resolved project and library dependencies.
After compilation finishes, the inventory shares directory membership and fingerprints only within its current task action; each execution reads them afresh.
Each JVM project resolves its compiler and runtime configurations in its own export task, and the root inventory consumes those revision-bound outputs without resolving another project's configurations.
The same inventory depends on working auxiliary compiler outputs, records their actual bytes, and rejects missing or changed outputs before accepting their generated/imported model roots.
Nonexistent directories remain explicit declarations without becoming model roots; compiler and harness outputs are build intermediates, and authored JMH roots inside excluded build directories fail verification.
The verifier compares the declaration inventory with both generated IML and imported Qodana roots, SDKs, language levels, and dependency closures.
Within each verification, library URLs share a resolved path only for the same container mapping and, for module-relative links, the same module directory.
Every dependency edge keeps its own identity, scope and multiplicity checks.
Git visibility checks consume the same file list as the compiler-view membership check.
Production JVM compilations retain separate compile/runtime closures; a dependency present only in the TEST scope cannot satisfy either production closure.
The selected Git revision, clean tracked bytes, authored membership, and SARIF revision must agree before declaration completeness can pass.
Missing owners or roots, paired omission from both models, wrong kinds or owners, duplicate roots or dependencies, broader paths, changed source membership, and unresolved required libraries fail verification.
Native consumers retain their exact canonical component `TestSource` links.
Other shared roots, including authored showcase inputs, are accepted only when the foreign owner independently declares the same exact root and kind in the configured project inventory.

**Index reuse**

Before analysis, the job reclaims disk space only if less than 40 GiB is free and logs free space again after cleanup.
The product job saves indexes and complete Loom inputs after the independent model and inspection activity checks, including runs that fail solely on ordinary findings.
PR and full scans generate the model before restoring indexes.
On a hosted runner with no local module cache, the model builder copies the restored dependency snapshot into the job's Gradle home.
This gives a library the same absolute path in the IDEA model whether Gradle downloaded it or found it in the snapshot.
The original snapshot stays read-only, and an existing local cache keeps the usual two locations.
The exact index key uses the paths and SHA-256 hashes that Gradle already recorded for library JARs on production, test, benchmark and auxiliary classpaths.
The library digest ignores repeated references and project output directories.
A different dependency snapshot with the same libraries can reuse the exact index.
If Loom rebuilds JARs at the same paths, the previous index can still seed the scan when the platform, wrapper, catalog, Java setup, Qodana profile and generated model match.
After verification, the job saves the refreshed index under the new library digest so later runs can avoid indexing the replaced JARs again.
The model digest includes every declared module file, the project file, the module table and the project SDK configuration.
Recomputing it after the scan detects restored IDE settings that would change the import.
Historical products without the selector use their own bootstrap and skip index reuse.
Workflow scheduling, artifact uploads and Python regression tests do not invalidate compatible indexes.
Private build-logic test sources and fixtures retain their standalone verification without invalidating product indexes.
Keeping matrix Gradle caches read-only limits storage pressure so these indexes and the complete Loom project cache can coexist.

**Inspecting a failed scan**

Every run recreates the project model and analysis reports and verifies every expected module.
The `qodana-model-evidence` artifact retains the fresh declaration inventory, generated IML/project metadata and bootstrap task log in their repository-relative paths.
The file `build/qodana/inspection-paths.json` records the analyzed revision, the base and merge base for a PR, changed files, selected compiler inputs, model digest and any reason for a full scan.
For a scoped scan, `build/qodana/changes.json` contains the actual input to the runner.
The `qodana-report` artifact retains the imported model, inspection logs and SARIF.
Report and model uploads run after failed analysis so available evidence remains inspectable.
Gradle task outcomes distinguish executed work from `NO-SOURCE`, `SKIPPED`, `UP-TO-DATE`, and `FROM-CACHE`; build-cache reuse does not establish current source membership or analysis.
Cold and reused-index runs must produce equivalent owner, root and dependency inventories for the revision and fresh reports.
If a JMH source set is missing, even a clean compile, a passing Detekt run and zero Qodana findings cannot show that Qodana analyzed it.
Disable an inspection only with an actionable rationale in the checked-in configuration.

## Update workflow dependencies

GitHub resolves each workflow's direct and transitive actions through [`actions.lock`](../../.github/workflows/actions.lock).
Use `$/.github/actions/…` for a composite action from this repository so its own dependencies are included.
Keep `./.github/workflows/…` for a reusable workflow.

Install [gh-actions-lock](https://github.com/github/gh-actions-lock) with `gh extension install github/gh-actions-lock`.
After editing a workflow or composite action, run `gh actions-lock --no-narrow` to keep the existing major tags.
Run `gh actions-lock --verify-local` to check coverage or `gh actions-lock --verify` to check the locked commits against GitHub.
Review and commit the lockfile with the action changes.
Use `gh actions-lock --relock --no-narrow` to deliberately refresh the commits behind existing tags.

## Controller regression checks

`Workflow checks` runs ShellCheck and Pyflakes on scripts in `.github/actions/`, checks shell syntax in Gradle and release scripts, and exercises the Java toolchain fixtures.
The two Python suites, project model and toolchain fixtures, publication tool compilation and release fixtures run concurrently in one checkout.
The Fabric sources and signed preparation fixtures each use their own temporary Gradle build.
The job waits for every command and reports each failure.
The scoped JVM fixture runs in a separate checkout from JVM coverage because it creates temporary benchmark sources.
Declare external production files consumed by TestKit fixtures as inputs of `build-logic:test` so source changes invalidate cached fixture results.
To check the action scripts locally, run `mise -C .github install --locked` and `mise -C .github exec -- bash check-workflows.sh`.
After changing a tool in `.github/mise.toml`, run `mise -C .github lock --platform linux-x64,windows-x64` and commit `.github/mise.lock` and any changed package graphs in `.github/.mise/locks/`.
Gradle dependencies and plugins remain in the version catalog.
Behavior tests cover changed-path ownership, missing or altered prepared artifacts, successful preparation followed by a failed destination, immutable-release recovery, service conflicts, and receipt restoration.
Checks do not enforce workflow prose or source statement order.

## Distribution and documentation

The [release workflow](release.md) runs full verification before preparing the signed archive, retries individual destinations and monitors moderation.
Documentation changes trigger Pages separately after merge.
The job generates the checked site once and restores previously rendered versions from `gh-pages`.
Staged-site validation and its public URL inventory run on every invocation without snapshotting the entire repository.
Runtime inputs to Pages include production source sets and Gradle definitions; private tests and ABI baselines do not trigger site generation.
See [Pages publication](release.md#pages-artifacts-and-deployment) and [documentation ownership](documentation.md#documentation-ownership).

The JVM workflow also supports an explicit paired measurement manifest; ordinary PRs without a `Performance-Inputs` declaration skip its Windows job.
See [paired JVM CI](performance-testkit.md#opt-in-paired-jvm-ci) for frozen inputs, supported collectors, process bounds and complete-attempt acceptance.
A nonempty manual `paired_manifest` must pass the existing immutable producer/consumer selection and exactly match the `Performance-Inputs` trailer before the planner emits any outputs.
This explicit dispatch selects the complete paired job and independent compiled fixture qualification without repeating ordinary JVM, Web, documentation or Minecraft verification.
The paired job retains its native boundary controls, full frozen collection and attempt archives.
Empty-input manual runs and ordinary PR planning keep their existing verification scope, including when the head declares performance inputs.
Measurement and Source preparation do not supply final-revision ordinary quality evidence for either the prepared subject or the shared driver; those revisions retain their independent required checks.

## Waiting for CI

Check `gh run view <run-id> --json status,conclusion` at intervals of three to five minutes.
Retrieve job, step, annotation and log details only after completion or failure, and only as needed to inspect the outcome.
If GitHub reports a rate limit, wait until its reset time before querying again.

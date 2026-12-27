# Release publication

Use **Publish release** on `master` to prepare, publish, or verify a signed release tag.
The controller reads the artifact list from the tagged build, so it needs no list of current or previous versions.
See [CI](ci.md) for routine checks and [documentation maintenance](documentation.md) for generated pages.

| Goal | Procedure |
| --- | --- |
| Test a release without publishing | [Non-publishing qualification](#non-publishing-qualification) |
| Publish a new signed tag | [Credentials](#credentials-and-project-setup), [preparation](#prepare-and-publish) and [destinations](#choose-publication-destinations) |
| Resume a partial publication or compare remote files | [Retry and verification](#retry-and-verification) with the original `prepared_run_id` |
| Follow a pending approval | [Approval monitoring and recovery](#approval-monitoring-and-recovery) |
| Verify the documentation snapshot | [Pages artifacts and deployment](#pages-artifacts-and-deployment) |

## Prepare and publish

Finish the release notes under `docs/releases`, update the product version, and create a signed annotated tag pointing at the product commit.
The tag must be verified by GitHub, match the build version, and belong to the controller's history.
The wildcard release-tag ruleset prevents updates and deletion without bypass actors.
The workflow checks the tag and ruleset again before each publication job.

Dispatch `publish-release.yml` with `operation=release`, `tag=vX.Y.Z`, the full `source_commit`, and `confirmation=release vX.Y.Z`.
Leave `prepared_run_id` empty only for the first preparation.
The protected `release` environment controls signing and publication credentials.

**Verification before signing**

Once the signed source passes validation, full-product verification and Qodana start independently.
The default `verification_topology=partitioned` splits common, publication inventory, browser and all Minecraft version checks across jobs.
Kover runs after its JVM tests.
Signing requires every transitive task in the tagged product's full command, regardless of which paths changed in the PR.
Use `verification_topology=full` for the original single-runner command, including when qualifying a product whose ownership model predates the partitioned route.
The single runner installs native dependencies while resolving npm packages, then waits for both phases to succeed before installing browsers.
The task observer disables up-to-date and build-cache reuse for tasks implementing Gradle's `VerificationTask` contract while retaining reusable dependency and compilation inputs.
Only **Prepare release** accesses the protected signing environment, after both verification and all required analysis succeed.
Its gate checks the actual product and controller checkouts, signed tag object, producer run and attempt, analysis report digests, and the complete verification artifact's downloaded digest and receipt inventory.
Missing, failed, cancelled, skipped, wrong-revision, or altered required evidence prevents signing and preparation reuse.
Successful verification from an earlier attempt of the same run remains attributable when only failed jobs are rerun.

**Signing and packaging**

Preparation builds and signs the artifacts and checks standalone Maven fixtures in a new isolated Maven repository, including the nested consumer builds.
When the product and controller commits match, explicit task paths configure the published runtimes on demand without loading the versioned game test projects again.
Preparation of a different revision retains the original full configuration.
The authoring fixture loads `strata-detekt-rules` by its coordinate and verifies every [guide example](../guides/authoring-checks.md).
Corrected code must have no findings, and incorrect code must trigger exactly one finding per rule.
Before browser verification, it installs Chromium, Firefox, WebKit, and their Linux system dependencies using the tagged product's pinned Playwright CLI.
Kotlin/JS and Kotlin/Wasm browser tests use the runner's Chrome through Karma, as they do in PR checks.
This keeps the host's browser sandbox in effect.
The controller selects Loom's remapped Fabric sources before signing and consumer verification when the tagged build also registers the unremapped development sources.
It applies the tagged runtime's declared Loom plugin before the root build configures that publication, so Maven and Gradle sources metadata refer to the same remapped JAR.
It resolves only that exact duplicate pair and fails preparation on any unexpected sources inventory.

For the signed 0.4.2 commit only, the confirmation and progress images have stale gallery digests.
Preparation recalculates those two digests from the tagged PNGs and compares the resulting Modrinth metadata with the controller's reviewed copy.
Any other difference stops preparation.
The manifest task checks every image against the reviewed metadata without changing the product checkout, tag, release notes or artifact inputs.

**Archive and Central usage**

The controller saves the Central inventory, selected artifacts and signatures, distribution manifests, release notes, public signing key and a SHA-256 digest for each file in `release-prepared.tar.gz`.
The manifest ties the files and the quality-check receipt to the signed tag object, product commit, controller commit, workflow run and attempt.
Preparation and rehearsal report the module count, file count and total size in the job summary.
Compare these figures with the remaining monthly allowance in the [Central Usage Center](https://central.sonatype.org/publish/publish-portal-usage-center/).
Central counts the files inside the upload ZIP at their stored sizes before transport compression.
Each Central payload has four checksums and a detached signature.
New bundles omit the [optional checksums of the signatures](https://central.sonatype.org/publish/reducing-publishing-usage/).
`prepared-<tag>-<attempt>` retains this archive in Actions for 90 days.
Publication jobs start only after preparation succeeds.

## Choose publication destinations

The tagged product's [Central module list](../../release/central-modules.txt) selects libraries for compilation, tests, tooling and embedding.
Review an addition with a concrete consumer and include the full set of target modules required by its Gradle metadata.
Run `./gradlew :verifyReleasePublicationMatrix` to check that the list contains every configured publication except the versioned Fabric runtimes exactly once.
The ordinary Paper and Velocity runtime JARs still expose compatibility entry points.
Preparation stops on an unclassified module, a missing or duplicate target, or a POM dependency, Gradle dependency or target redirect to an omitted Strata module.
The prepared `maven-coordinates.txt`, `maven-files.txt` and Central ZIP describe only that selection.

The [Fabric installation example](../guides/installation.md#fabric-client-and-server) uses Modrinth Maven for each versioned runtime.
Preparation matches every Fabric target to its signed local JAR and saves that JAR once in `modrinth/artifacts/` with its original detached signature.
GitHub, Modrinth and CurseForge use the same JAR.
Fabric sources and metadata remain available to local build checks and stay out of the Central upload.

After preparation, the selected Maven Central, GitHub, Modrinth, CurseForge and Hangar jobs run in parallel.
An outage affects only that destination.
Each job reuses an exact match, can publish a missing item and stops on a partial or conflicting publication.
The controller publishes and verifies the saved bundle without configuring, building, testing or signing the product again.

GitHub receives the Fabric JARs and installable Paper/Folia and Velocity plugin JARs, their original signatures, and the preparation archive before its release becomes public and immutable.
When the product supplies a Hangar manifest, preparation matches both installable `plugin` classifiers against the signed build inventory and checks their names, sizes and SHA-256 digests.
It saves those JARs and signatures under `hangar/artifacts/` for GitHub and Hangar.
Older product tags without a Central module list keep their original Fabric coordinates during preparation.
Preparation saves this destination inventory in `github-files.txt`; historical preparations without it retain their original Fabric-only asset inventory for retries and verification.
After creating a draft, the controller retries its read-only lookup briefly; if it stays invisible, publication stops and can resume from the same preparation.
It does not fetch signatures from Maven Central or wait for Central publication.

## Retry and verification

For a partial failure, rerun the failed jobs or dispatch `operation=release` with the original `prepared_run_id` and only the failed destinations enabled.
The preparation job must have succeeded, but the original run may have failed later.
`operation=verify` requires that same `prepared_run_id` and confirmation `verify vX.Y.Z`; it performs remote reads and artifact comparisons without publication.

| Input | Enabled behavior |
| --- | --- |
| `maven_central` | Publish an absent Maven release or verify its exact files and signatures. Disabled destinations perform no remote checks. |
| `github_release` | Create/resume the draft, check every asset, and publish it; verification requires a public exact release. |
| `modrinth` | Add missing listed Fabric versions and verify their files independently of project review or description changes. |
| `curseforge` | Add missing Fabric files using trusted upload receipts; optional read access also verifies public downloads. |
| `hangar` | Add or reuse one Paper/Velocity version and verify its downloads. |

Enable at least one destination.
Each selected job writes its own receipt.
A retry downloads the original Actions artifact or, after expiry, the matching immutable GitHub Release archive.
Both paths validate its producer, source identity, complete inventory, and hashes.
The retry stops if the archive is missing, the tag object differs or preparation failed.
It never rebuilds the release.

Published Maven downloads are compared with the saved inventory and their original detached signatures.
Portal verification still requires and checks every signature checksum when the saved preparation contains them.
Final Central verification saves the base files and detached signatures from the successful inspection.
It checks every file, checksum and signature, limits retries for reads and propagation, and removes partial staging on failure or cancellation.
Reusing the inspected files reduces duplicate reads in the local fixture.
That fixture cannot measure Sonatype processing or public propagation time.

Unsigned verification retains sanitized phase consoles, identities and timings, available test XML/HTML, browser/native parity output, loaded-client logs, and crash reports in a separate attempt-qualified artifact, including after failure.
Phases that never reach screenshot capture are recorded without requiring nonexistent screenshots.
Signing diagnostics are retained separately from both unsigned evidence and immutable publication inputs.
After validating the archive, the result summary lists the original producer run, attempt and digest alongside the inputs for retrying individual destinations.
Unexpected skips and cancellation fail result aggregation.

Before any product task runs, the verification controller permits one retry after 60 seconds for Maven Central HTTP 429 or a specific interrupted Loom progress operation while downloading a Minecraft client or server JAR.
The original log and phase record remain in the evidence bundle under `rate-limited/` or `interrupted-download/` respectively.
Inspect the primary cause before retrying.
Compiler errors, assertions, quality findings and integrity conflicts require a correction.
For a demonstrated transient infrastructure failure, rerun only failed jobs and their dependents.
A rerun retains the original controller revision; a controller fix requires a new dispatch using the original successful `prepared_run_id`.
The signing gate also refuses another preparation when the same run already saved a signed archive; select its original producer for recovery.

## Non-publishing qualification

**Release rehearsal** accepts full immutable `source_commit` and `controller_commit` SHAs and a `serial`, `overlap` or `partitioned` topology.
The controller SHA must match the dispatched workflow revision.
It keeps the product's existing stable build version and generates rehearsal notes outside the source checkout, so it requires neither a new version nor a release tag.
All topologies share production's verification, analysis, signed packaging, standalone consumers and archive assembly.
Every topology uses a separate signing runner, so comparisons include its setup cost.

| Rehearsal topology | Scheduling |
| --- | --- |
| `serial` | Verification starts after analysis finishes. |
| `overlap` | Analysis and verification start independently. |
| `partitioned` | Analysis overlaps verification on up to 28 runners for common and browser checks, publication inventory, build logic and versioned Minecraft clients. |

Every release topology runs one [complete product scan](ci.md#qodana-model) and passes its report digest to the signing gate.
The verification planner exports the selected product's original full-command graph and derives check owners and all supported Minecraft versions from that product.
If Gradle initially reports only the tasks needed to load the included plugin, a second dry run inventories the included check and must preserve every bootstrap task.
Planning only lists tasks.
Each shard must run its checks and save its reports, source identity, command, runner profile and producer attempt.

**How partitioned verification assigns tasks**

When the full graph includes published host verification, the root and component benchmark checks run together with all adapters configured and verify every published ABI.
The common, Web and Minecraft checks then leave the compiler ABI checks to that inventory.
Common coverage requests every HTML and XML report by its full task path and configures projects on demand.
When a versioned runtime has a JVM test, a Kover verification task and both report tasks in that graph, common coverage runs its test and coverage gate together.
Its Minecraft shard still runs the integration tests and both loaded clients.
Products without that inventory retain the full common configuration.
A separate runner verifies the included build alongside common coverage if the full graph includes the build logic check.

The npm preparation step resolves the JavaScript workspace for Playwright without configuring Minecraft adapters.
If the product includes Wasm tests, Web checks prepare a separate Wasm workspace.
Common and Web checks share one Gradle invocation if the full graph includes the published inventory, aggregate JVM coverage and both reports for all four JVM-backed Web projects.
That invocation explicitly selects every browser project so Kover, the multiplatform test reports and browser parity checks can use the same fresh JVM results.
The combined runner must still produce successful npm and browser installation records.
Products missing any of the required checks, test tasks or reports retain separate common and Web runners with independent JVM results.

Aggregation downloads up to four shard archives concurrently, verifies each immutable artifact and records the producers in plan order.
It requires every planned shard and coverage of every task in the original transitive graph before the signing gate can pass.
Successful shards from an earlier attempt of the same run remain attributable when only failed jobs are rerun; a changed product, controller or plan cannot reuse them.
Production uses the qualified partitioned topology by default and retains `full` as an explicit fallback.
The [qualification evidence](https://github.com/sya-ri/strata/pull/482) compares one unchanged product with the complete command, including original task, test and diagnostic inventories, actual toolchains, runner image and signed preparation.

**Running a rehearsal**

If the default branch has yet to register the workflow, start it from the implementation branch through **JVM checks**.

```shell
gh workflow run jvm.yml --ref <controller-branch> -f rehearsal_source_commit=<full-product-sha> -f rehearsal_topology=serial
```

Use `rehearsal_topology=overlap` for the paired scheduling plan.
The wrapper forbids mixing rehearsal with paired performance inputs or selected-client inputs, and requires the selected rehearsal to succeed.
After registration, dispatch `release-rehearsal.yml` directly with the same product and controller SHAs and `topology`.
Follow [CI waiting](ci.md#waiting-for-ci) to check the outcome without repeatedly retrieving job details.

Rehearsals generate a disposable signing key and retain only explicitly named rehearsal archives and diagnostics.
They have no release environment, production signing/upload secrets, publication jobs, tag/release write permissions, Pages deployment, or publication-monitor dispatch.
Their manifest schema and scope are rejected by production prepared-release validation, independently of the existing producer-workflow check.
The local preparation fixture exercises real Gradle signatures, an initially empty Maven repository, nested consumer resolution, the task observer and production rejection without external publication.
Ordinary controller fixtures exercise failed/cancelled gates, late assertions, transient read failures, altered evidence, original-archive recovery and uncertain publication writes.

**Comparing runs**

For matched trials, keep the product, task list, toolchains and runner class fixed.
Record both controller revisions and alternate their order.
Record which reusable inputs were cold or warm and always recreate acceptance evidence.
Rehearsal reads existing Gradle caches, and the unsigned planner can share its resolved dependencies with subsequent jobs on a cache miss.
The first samples do not establish controlled cold/warm performance parity.
Job/step timestamps, phase durations and aggregate runner-minutes by OS are retained with their revision and attempt identities.
When GitHub carries a completed job into a new attempt under another ID, the timing report links it to the original execution and counts its runner time once.
A new execution of the same job counts separately.
Verification also records actual installed Java versions, runner image/architecture, logical processor count and hashes of the selected toolchain catalog and wrapper inputs.
The summary labels unavailable resource/dependency-ready observations and excludes its still-running result job and post-summary time.
Where practical, compare preparation-to-ready times over at least three matched repetitions and report the median and range.
Track public visibility and Pages separately.
Controller fixtures alone cannot establish time savings, full-matrix equivalence or faster Central reads.

After independently checking the producer and ZIP digests, extract each successful verification artifact and run `python3 release/compare-verification.py <baseline-directory> <candidate-directory>`.
The retained comparison requires the unchanged product and full-command contract, validates each receipt inventory, and checks transitive tasks, diagnostic paths, JUnit case identities and multiplicities, failures, toolchains and runner classes.
Karma includes the Chrome version in Kotlin/JS case names.
If a runner image update changes those names, exclude the pair and repeat the measurement with matching browsers.
Shared prerequisites may run in multiple shards, so extra fresh evidence is allowed; missing baseline evidence is an error.
Requalify ownership changes against the complete command before adopting them; read concurrency still requires its own measurements.

## Credentials and project setup

| Secret | Scope | Purpose |
| --- | --- | --- |
| `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD` | Protected `release` environment | Publisher Portal publication and verification |
| `SIGNING_KEY`, `SIGNING_PASSWORD` | Protected `release` environment | First preparation only |
| `MODRINTH_TOKEN` | Protected `release` environment | Modrinth version publication and authenticated reconciliation |
| `CURSEFORGE_TOKEN` | Protected `release` environment | CurseForge uploads |
| `CURSEFORGE_API_KEY` | Optional repository secret | CurseForge remote reconciliation, approval monitoring, and download verification |
| `HANGAR_API_TOKEN` | Protected `release` environment | Hangar permission checks, uploads, and private version observation |

Project identities live in `release/modrinth-project.json`, `release/curseforge-project.json`, and `release/hangar-project.json`.
Keep an unconfigured destination disabled.
Hangar requires a project-scoped key with `view_public_info` and `create_version`; the official Gradle publisher uploads the saved Paper and Velocity JARs together.
Folia uses the Paper artifact.

CurseForge's upload token and read API key are separate credentials.
Do not shadow the repository read key with another environment value.
Without the read key, accepted file IDs still prevent duplicate submissions, but public status and download verification are explicitly unchecked.
If CurseForge rejects a configured key, verification fails.

With the read key, reconciliation checks the identity and contents of existing files independently of the upload version catalog.
Only missing files require upload tags.
Before each CurseForge write, the client persists an attempting record and then records the accepted file ID.
The attempt-qualified receipt is uploaded even on failure.
Later runs validate historical receipts and their producer/digest before continuing; an uncertain write or missing prior receipt forbids another upload until reconciled.
The workflow run title and CurseForge stage-step name are part of that history lookup contract.
Upload acceptance does not imply moderation approval.

## Approval monitoring and recovery

`publication-status.yml` reads successful publication receipts on completion and hourly.
It checks anonymous Modrinth version visibility and Hangar visibility, plus CurseForge status when the optional read key exists, then requests one protected verification run using the original preparation.
The monitor checks up to four versions or files at a time within each service and stops before the next batch if any item is pending.
It neither retries uploads nor changes project descriptions or moderation state.
A failed verification requires inspection and an explicit retry.
The run summary and independent destination receipts distinguish accepted uploads, pending moderation, verified downloads, and unchecked CurseForge status.

Documentation CI checks skill generation and project descriptions separately from binary publication.
Update project pages from the generated files in `docs/publication` using each service's project tools.
A project page or Pages failure does not invalidate or rebuild published binaries.

## Pages artifacts and deployment

GitHub Pages serves [the guides](https://strata.s7a.dev/) at the site root, the [development API](https://strata.s7a.dev/api/) under `/api/` and [interactive demos](https://strata.s7a.dev/demos/) under `/demos/`.
Dokka's version menu lists the development API (`dev`) first and releases in descending numeric order.
Each release stays under `/api/older/<version>/` with its own demos and links to the tagged guides.

`pages.yml` runs for documentation inputs on `master`, or with `release_tag` to add a newly published release.
The release workflow dispatches that addition separately from binary publication.
The Pages job restores rendered history from `gh-pages`, generates a missing new release once, and passes existing release directories to the plugin without rebuilding their tags.
For a missing release it checks out the commit verified against the signed tag.
When the project settings and documentation build match the controller, the release uses the same single integration target as development and keeps every runtime for Dokka.
Other tags use their complete project model.
The first migration imports historical HTML from a successful Pages artifact and adds each version's `version.json` metadata.
If neither saved history nor an eligible migration artifact exists, migration stops and requires the existing rendered site.

Before assembly, staging checks that every saved release retains its source receipt and adds the original Dokka tree to the `gh-pages` worktree's Git index.
Each receipt records the version's tag and commit, so its source links can be checked against that revision.
The workflow then [assembles the site](documentation.md#api-site-and-pages) and checks links across the guides, API and demos before pushing the archive.
The deployment job publishes `build/website` through the `github-pages` environment.
Actions retains that artifact for 30 days.
If the archive branch needs to be restored, the release snapshots are in `api/older/` in the artifact.
The separate `releases/` directory contains the VitePress release notes.

# Unihex natural-bounds comparison inputs

This benchmark changes only `FontHexGlyph.bounds` and measures both the helper and the public operations that use it.
Full traces, all thirty acceptance controls and the measurements are still **Pending**.
Qualifying the observer verifies the method and marker entries, bounded reporting of loaded origins and class preparation for zero-call cases.
It cannot establish a performance improvement.

The baseline is master at `2e8088d8c9281b0a3bb34249fdd058cdd7231112`, which includes Qodana checks for all JMH sources and the paired JVM preflight.
Its runtime source matches the original baseline `414cb972ffa8c89a4aee2102d1dc2834dbe32eae`.
Use identical fixture and collector preparation for both runtimes and declare any shared prerequisites before collection.
The final HEAD commit's `Performance-Inputs` trailer identifies the producer's compiled observer qualification, including the loaded code and process records for the controls below.

**Inputs**

| File | Contents |
| --- | --- |
| [Fixture table](fixtures.tsv) | 36 immutable fixtures |
| [Comparison table](comparisons.tsv) | 120 geometry rows and twelve additional end-to-end consumer controls |
| [Measurement matrix](measurements.tsv) | 792 Pending cells across 132 rows, with three independent Standard collections for each of the baseline and candidate |
| [Independent controls](controls.tsv) | All thirty acceptance bindings. A control must run to pass. |
| `assets.zip` | Original detached ZIP and font documents and a checkerboard PNG |

The TrueType control also registers the repository's original redistributable font as `cc0-geometric-font`.

Each geometry input has exactly two records, U+0041 and U+0042, with identical sixteen-row bits.
Width 8, 16, 24 and 32 each have Empty, AllInk, LeftEdge, RightEdge, CenteredSparse and DisjointExtrema inputs.
The independent scalar reference retains the original unsigned Long shift, inclusive extrema and complete cropped ARGB array.
It never calls the changed bounds or ink implementation for expected output.
Unit tests additionally cover every single row/column, outside-width and signed bits, deterministic sparse combinations, noncodec widths, arbitrary owned row counts, defensive ownership, checked arithmetic and failure boundaries.

**What each operation measures**

| Operation | Scope |
| --- | --- |
| NaturalBounds | Calls the runtime class through the same method handle on both sides. |
| PublicUncachedGlyph | Uses the public snapshot and engine with both entry and byte limits set to zero. Provider preflight runs outside timing. |
| EngineLifecycle | Includes cold provider initialization. |
| CompleteDirtyTextFrame | Publishes the alternate literal and completes a retained frame using compiled source-backed Text, ContainerLabel styling, a 320×40 logical viewport and the default 4096-entry/16 MiB font cache. |

Frame setup attaches and primes A/B.
A top-start Stack keeps the full viewport while allowing Text its natural size.
The replacement control uses the same layout.
Keep dirty frames in the comparison even when they perform zero natural scans.

Full independent ARGB, layout, pointer and semantics checks use physical densities one through three outside CPU timing.
Profile textures come from the unchanged compiled `ComponentProfile` factory; its bytes are part of the identical fixture archive.
Default font options, complete capabilities, provider/filter order and override documents stay fixed.
No source generation, archive creation, file reads or reference-pixel computation occurs inside a sampled glyph/frame operation.
Source loading, profile construction, attachment, use and close stay inside their explicitly named lifecycle/replacement control boundaries.

**Preparing the comparison**

Use generated-fixture discovery and the `verifyWork()` check.
Select `UnihexBoundsBenchmark,UnihexBoundsControlBenchmark` through `strata.performance.benchmarks` with the shared collector and Standard settings from [the component task](../../../../build.gradle.kts).
Preparation and fixture checks use the JVM-only model.
Final verification requires the full model.

The producer's paired manifest, selected by the final commit's `Performance-Inputs` trailer, runs the comparison on the shared Windows CPU runner.
Its pinned source patches recreate the same fixture and collector from the baseline on both sides.
Only `FontHexGlyph.kt` differs.
Each of three baseline and three candidate AverageTime collections must include all 132 cases (792 cells).
Repeat the complete comparison in SampleTime mode (792 additional cells).

Input attributes preserve the five original resource files and qualification bytes across checkouts.
Use the dependency and Java byte pins from the saved qualification of known controls.
Preserve the compiled fixture, collector and runtime bytes before checking them, even if the manifest already declares their expected hashes.
Source archive hashes, loaded origins, CPU availability, controls, collection costs and measurements remain Pending until the full run finishes.

Register `assets.zip`, `fixtures.tsv`, `comparisons.tsv`, `measurements.tsv` and `controls.tsv` in the `strata.performance.fixtureInputs` properties manifest.
Use labels of the form `unihex-bounds-<filename>` and exact absolute paths to regular files.
Keep the same files for both runs along with the collector's required library, native and TrueType controls.

**Configuring the profiler**

Run `ComponentPerformanceEvidence` with the same packaged fixture, collector, harness and control classpath.
Swap only the declared runtime archives.
Keep the shared archive/class-tree and normal parent/fork classloader certification enabled.
Use average-time mode, three one-second warmups, five one-second measurement iterations, one fork, one worker, GC profiling and the same `UnihexBoundsCpuProfiler` on both sides.
Pass `-Pstrata.performance.profilers=dev.s7a.strata.quality.benchmark.UnihexBoundsCpuProfiler` to the existing component task for every baseline and candidate invocation.
The adapter delegates measurement to `JvmPerformanceMeter` without adding a controller or sampling loop.
`unihex.processCpu` divides fork process CPU nanoseconds, including iteration bookkeeping, JIT and GC, by JMH's actual all-operation count.
JMH elapsed microseconds per operation and `gc.alloc.rate.norm` bytes per operation are separate metrics.
Do not label the JMH controller thread's CPU as workload CPU, replace unsupported values with zero or infer allocation savings from bit expressions.
See the pinned primary [JMH iteration metadata](https://github.com/openjdk/jmh/blob/1.37/jmh-core/src/main/java/org/openjdk/jmh/results/IterationResultMetaData.java) and [GC normalization](https://github.com/openjdk/jmh/blob/1.37/jmh-core/src/main/java/org/openjdk/jmh/profile/GCProfiler.java) for the actual-operation denominator.

**Checks before timing**

In each preserved source workspace the manifest's `test_gates` run `:runtime:minecraft:test`, `:runtime:minecraft-fonts-lwjgl:test` and `:runtime:minecraft-fonts-lwjgl:fontTestMinecraft263`.
Each required JUnit method must run exactly once and pass.
The bounded Test profile disables output reuse and filtering.
The driver saves all original JUnit XML, including failed runs.
Controls 8–13, 20 and 28–30 retain their original scalar, ownership, failure and lifetime assertions; the private scalar helpers are exercised through their actual JUnit callers.
The CPU native-font tests additionally exercise real provider and PNG ownership against both runtimes.
Loaded OpenGL/Vulkan/native-font parity and all supported targets remain final acceptance requirements.
Both sides' independent tests, complete work gates and actual traces finish before any timed collection.

**Qualifying the observer**

First test the compiled observer with one, three and zero bounds calls plus a caught closed-engine failure independently observed through a JDI exception event.
Run the original R127 TrueType, R128 Bitmap and R129 SnapshotLoad rows to verify their zero bounds calls and return channels.
Before tracing or timing, tie the qualification to the compiled controller and worker hashes, preserved code and dependencies, PID-qualified loaded origins, finite VM caps and natural release of the owning Job.

Run the packaged `UnihexBoundsMethodTrace` through the shared compiled preflight for R001–R132.
Each worker calls `UnihexBoundsWorkEvidence` for one row on the preserved classpath.
JDK JDI sets breakpoints at code index zero of `FontHexGlyph.bounds()Lkotlin/ranges/IntRange;` and every selected cache-miss, raster and image-factory overload.
The controller installs exact entries while class preparation is suspended, handles already prepared classes, and rejects missing, ambiguous or non-executable entries.
The trace worker prepares the bounds class outside the operation so snapshot-only and non-Unihex controls also have an installed observer; neither frozen bounds class has a static initializer.

Both marker descriptors use exact entry breakpoints.
The observer enables return and exception notifications only for the operation thread and only between the begin and end markers.
Setup and teardown stay outside every operation count.
The observer checks Unihex returns independently.
A null return means the result was absent, while a successful nonnull return records a constructed raster.
Public glyph calls, provider cache misses, bitmap cell misses, native raster requests and image-factory entries have separate counters.
Image-factory entries are not a count of completed rasters.
The marker adapter accepts actual String-reference arguments to both `PrintStream.println(String)` and `println(Object)`, suppresses only nested println delegation and retains the observed descriptor.
The operation thread owns each boundary, and a missing, repeated or incomplete boundary fails qualification instead of becoming a zero count.

Startup class loads go to a retained PID-decorated file so a launching connector cannot block on an unavailable pipe.
After the child exits naturally, the controller sends each unique required origin line to the verifier through the bounded shared console and keeps the full class-load file as a pinned artifact.
A missing or duplicate required origin fails the controller, and no console or artifact cap increases.
Keep trace runtime/fixture/classpath identities bound to the actual preserved archives used by collection.
Run external method tracing separately from CPU and allocation timing without instrumenting the measured runtime archives.

**Interpreting results**

Keep post-operation diagnostics for dirty Text frames separate from method counts.
For each nonempty scan, the original source predicts 16×width ink predicates.
The candidate code calls for sixteen row reads and OR combinations, one width mask and two bit-extrema operations.
These source-level counts cannot determine machine instruction totals or the number of scans a Text frame actually performs.

Each side uses repetition indexes zero, one and two with fresh immutable output directories.
The shared JMH evidence processor validates raw result digests, loaded collector/harness/fixture/runtime origins, controlled settings and the complete 132-row matrix.
Preserve its validated elapsed/allocation comparison and the same raw receipt's process-CPU secondary metric.
Record natural scans, cache misses, constructed rasters, scalar expressions, row reads and complete frame work in separate columns.
Retain every unchanged or slower row and explicitly narrow or reject the optimization if whole-operation results do not support it.
Scalar-only results establish no native, GPU, upload or FPS gain.
Native timing, source/metadata/output upload bytes and offscreen-through-GUI/GUI-only GPU metrics are N/A unless an additional complete native comparison is separately qualified.

**Review requirements**

A Draft can include the full source before formal collection.
Before marking it Ready, run `./gradlew check koverHtmlReport koverXmlReport -Pkover` on the revision under review.
Require passing JVM, quality and ABI checks, Kover HTML and XML reports after JVM tests, Qodana, scoped CI on the final commit and all 22 supported Minecraft targets.
Check applicable OpenGL, Vulkan and native-font parity, including font ownership and lifetime controls.
Inspect publication artifacts if packaging or publication changes.
Watch CI with `gh run watch <run-id> --exit-status --interval 600` and keep the original watch running.
Readiness, merge and issue closure are separate decisions.

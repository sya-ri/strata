# Performance measurement boundaries

Keep performance collectors, monitoring entry points, diagnostic observers and cumulative work counters out of the production API and runtime artifacts.
Even a disabled measurement hook makes ordinary processing depend on instrumentation.
The runtime still needs frame timestamps, protocol deadlines, cache admission limits, resource ownership and GPU-consumption fences to operate.
Preserve that state when tests inspect it.

The optional [performance testkit](performance-testkit.md#collection-ownership) times operations, collects CPU and allocation data, stores samples and writes reports with distributions and provenance.
Use `JvmPerformanceRunner`, `JvmPerformanceSchedule` or the existing JMH harness to surround complete public operations.
Preparation, independent assertions and report storage stay outside the measured interval.
For native measurements, observe frame boundaries through the framework without adding callbacks to Strata.
Report diagnostic and externally instrumented runs separately from uninstrumented timings, identifying the runtime and collector bytes for each run.

## Correctness and work evidence

Test fixtures may count calls to their own content, node, subscription, texture-factory and cleanup callbacks.
Keep the probes in test or verification sources and run the original operation against the real runtime.
Use actual frame identity, immutable command snapshots, complete pixel comparisons, input results and resource release for independent behavioral verification.
For additional counts, use an external profiler or test-only instrumentation.
Keep both out of the production package and ordinary runs.

Report missing work or upload metrics as unavailable, even if the code suggests a callback count of zero.
A requested `WorkExpectation` fails without a measurement.
The testkit's `RuntimeWorkMonitor` can read counts from older releases that expose the former internal capability.
It reports unavailable for the current runtime, whose hosts and screens no longer expose `RuntimeUiDiagnosticsOwner` or `UiRenderMonitor`.

## Overlapping content and overlays

When a lower node changes, the paint pipeline regenerates its dirty commands and assembles the full display list in order.
It includes cached foreground sibling commands, child clips, post-child overlays and root overlays.
This lets the renderer reuse foreground commands without calling their painters again.
A child geometry change propagates measure/layout and conservative paint invalidation to ancestors.
Painting directly over the previous final image would leave stale color under a semi-transparent foreground when the lower content clears.

Regression fixtures verify callback reuse through their own probes and compare complete ordered commands and pixels with independent references.
Native portable reuse keys a complete ordered command run, so a changed lower command can require recomposition with an unchanged overlay.
Strata does not promise per-node damage rectangles or independent textures for every overlapping component.
Reduced callback work alone establishes no GPU-time or FPS improvement.

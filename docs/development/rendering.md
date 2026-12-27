# Rendering contracts

The retained engine emits drawing commands in paint order.
Headless and platform renderers must preserve that order, including when they mix portable commands with native content.
See [headless rendering](../guides/headless.md) for application and test entry points and [performance](../development/performance.md) for cache keys, limits and release checks.

## Retained operation contract

`UiTree` binds to its creating thread and rejects reentrant operational methods and close calls.
An empty tree measures to `IntSize.Zero`, performs no layout work, and returns empty paint, input, and semantics results.
Validation runs before mutation, so recursive structure checks, duplicate keyed siblings, and element-local validation failures leave the active tree unchanged.
Once reconciliation, lifecycle or pipeline work begins, an uncaught failure poisons the tree.
Callback errors, including capability and scope errors, poison `UiTree` only if they escape the active callback.
The tree clears retained ownership and attempts cleanup, preserving the primary `Throwable` instance and suppressing later distinct cleanup failures.
`close` records `Closed` before callbacks and continues cleanup even if a callback fails.
Even if cleanup fails, the tree stays `Closed` and calling close again after completion has no effect.

Measure, layout, paint, input and semantics each enforce their phase preconditions.
Invalidation inside a callback remains pending because the current dirty bit is cleared before the callback runs.

| Phase | What a clean node can reuse | What invalidation marks dirty |
| --- | --- | --- |
| Measure | Cached size under equal constraints | Local measure, layout, paint and semantics, plus measurement on every ancestor |
| Layout | Child placements | Local layout, paint and semantics |
| Paint | Complete local display lists under the current accumulated transform | Local paint cache |
| Semantics | Complete local payloads combined with current outward-projected bounds | Local semantics cache |

Neither measure nor layout invalidation directly marks descendants dirty.
Ancestor traversal reaches an invalidated node only while it is placed.
Clean paint branches share immutable sequences of subtree commands.
When a paint or structural change propagates, the engine updates which commands appear and in what order without rerunning clean local callbacks.

Scope objects are owner-thread and callback-lifetime capabilities.
An out-of-range child index throws `IllegalArgumentException`.
A second measurement or placement, placement of an unmeasured child, or access after callback completion throws `IllegalStateException`.
The same failures from another thread are rejected before state mutation.

The core returns non-premultiplied ARGB values with alpha in the high byte followed by red, green, and blue.
Draw commands and semantics entries preserve parent-before-child and local emission order.
The backend must execute draw commands in that order.
The core preserves local and descendant overflow by default.
Before repeating a background segment, Minecraft bounds the expansion to 65,536 commands and Web bounds it to 4,096 canvas elements.
Larger grids stretch that segment once, preserving its original destination and any separate border segments.
A Minecraft scroll surface reserves three extra segments per axis for phase and partial pixels and omits a separator beyond the representable lower edge.
Every resize computes the mapping again from the new allocation.
A node that implements `ClipChildrenNode` emits a balanced clip around effective descendant painting and gates descendant pointer hit testing to its measured half-open bounds, while its own regular and post-child overlay paint remain unclipped by that marker.
Pointer hit testing uses half-open bounds, visits deepest and latest-painted candidates first, and bubbles ignored events.
Pointer hover is a separate typed node capability evaluated for every placed node before move dispatch, producing distinct enter and exit transitions without changing ordinary consumption.
The [session input contract](ui-sessions.md#frames-and-input) defines focused dispatch, traversal, activation, and input reset.

Modifiers create effective pipeline ancestry while preserving logical component identity and children.
Follow the [Modifier SPI](../reference/modifier-spi.md) for reconciliation, lifecycle, callback scopes, and parent-data lookup.

## Headless rasterization

The headless facade validates positive logical width, height, and scale before description validation, node creation, or lifecycle hooks.
It checks physical width, height, and row-major area with checked integer arithmetic and reports arithmetic failure instead of wrapping or allocating an invalid image.
Low-level commands are snapshotted in list order, validated for balanced nested child clips, intersected with those clips and the positive logical viewport, and painted onto transparent black.
Clips use final physical pixel-center coverage, including fractional transformed viewport edges.
A partial physical block does not change the source coordinate used by an integer image command.
BlitImage selects the nearest source texel at each logical pixel center and replicates it at the requested integer scale.
BlitImagePixels instead samples each physical output pixel center, preserving the full resolution of a native Canvas capture.
Subsequent logical fills and image overlays blend separately against each physical destination pixel, without erasing existing subpixel detail.
Coordinates are top-left origin, x-right, y-down, and half-open.

Painting uses straight ARGB Porter-Duff source-over with Long intermediates.
For source alpha `sa`, destination alpha `da`, and channel values `sc` and `dc`, `alphaN = sa * 255 + da * (255 - sa)`, `oa = floor((alphaN + 127) / 255)`, and when `alphaN != 0` each channel is `floor((sc * sa * 255 + dc * da * (255 - sa) + floor(alphaN / 2)) / alphaN)`.
When `alphaN == 0`, the result is exactly `0x00000000`.
Transparent sources are no-ops, opaque sources replace, and there is no interpolation, gamma conversion, saturation, or clipping beyond the viewport and explicit retained child clips.

Images expose only immutable reads, fresh pixel copies, and deterministic PNG encoding.
PNG output contains exactly one IHDR, one IDAT, and one IEND in that order, uses noninterlaced RGBA8 filter-zero rows, deterministic stored DEFLATE blocks no larger than 65,535 bytes, and checked CRC32 and Adler32 values.
Frames retain no description, tree, or draw-command list; semantics are defensive, logical, unscaled, unclipped, and in core emission order.
The exact built-in layout measurement, wrapping, weight, arrangement, alignment, and overflow contracts are defined in [layout reference](../reference/layout.md).
The headless adapter's fixed-viewport, clipping, source-over, scaling, PNG, and immutable semantics contracts are exercised by its module tests.

`SampledImage` maps final physical pixel centers through its original fractional destination into the source image.
It multiplies normalized source and tint channels without intermediate eight-bit rounding, discards samples below the alpha cutoff, and applies normalized floating-point source-over before final half-up quantization.
The original source/destination mapping survives viewport clipping.
When both destination edges on an axis round-trip through integral physical coordinates, interpolate relative to those physical edges.
For example, the center at 14.5 in a span from 12 to 27 maps to texel 1 of six at both 1× and 3×, even when the clip starts inside the span.
Dividing the center by three before subtracting the logical origin can put it just below the boundary.
A fractional edge that fails the round trip keeps the original logical transform.
Neither path changes half-open coverage or the logical-center sampling of legacy blits.
The Web presenter leaves unknown native payloads transparent.
Fabric uses `MinecraftPlatformCommands.supportedCommands` to preflight the complete display list before submission.
A payload with no matching renderer or several matches is transparent, and the optional callback identifies the command and its matching handlers.
Strict `validate` still rejects either configuration, and renderer validity checks and drawing failures propagate normally.
Custom backends must implement every emitted command or preflight unsupported commands before partial output.
See [source compatibility](../reference/element-spi.md#source-compatibility).

## Native inventory overlays

The versioned Fabric screen presents authoritative carried items and the hovered bound Slot's tooltip after the complete portable/native command stream.
Only the current session's pointer owner submits these overlays.
The inventory bridge borrows its existing hit-tested binding and copied item snapshot for the call; tooltip data is not another retained cache or authoritative inventory representation.
The target's complete ItemStack tooltip overload owns native formatting, item-provided images and style, current advanced-tooltip settings and viewport-aware positioning.
Compile-time source families preserve the target's carried-item eligibility rule, including native item-tooltip components where the original container screen allows them while carrying.
Detaching a binding clears its hover reference, and screen replacement or close cannot transfer that reference to another host.
Loaded acceptance compares complete frames with the original vanilla container-screen tooltip method, using real server-owned fixture stacks and the ordinary native pointer boundary.

## Native Canvas presentation

The Canvas element implements ordinary measure, paint, frame-cutoff, and session-attachment capabilities and does not add concrete-component dispatch to core or ComponentRuntime.
The source remains externally owned, while each attached node owns a fresh binding identified by a scalar CanvasId that survives source replacement and session reattachment.
Bindings close before replacement or suspension, and all acquired resources must be released if opening a binding fails.
CPU observers only enqueue the newest revision on any thread; timed and untimed frames commit it through the global two-phase cutoff described in [UI sessions](../development/ui-sessions.md).

The Fabric presenter prepares each attachment at most once after final layout and hover convergence for the actual native presentation.
Declaration evaluation, measurement, cached painting, and extra host frames never execute a native producer.
Native Canvas payloads in core draw commands and RuntimeUiFrame contain only immutable device and attachment identifiers; the separate prepared presentation adds generation tokens.
Portable commands may retain immutable image pixels, but neither kind of command retains native handles, renderers, nodes, or hosts.
NativeCanvasDevice resolves them into a separate immutable presentation and rejects foreign or expired identities before any partial GUI output.
Use `NativeCanvasPresentation.captureOrNull()` when a detached portable capture is optional.
It returns null for an uncommitted request, a foreign device, an unknown payload, or a missing, ambiguous or mismatched snapshot.
The strict `capture()` entry point still rejects incomplete evidence.
The extensible MinecraftPlatformCommandRenderer boundary validates the complete mixed command list before rendering and preserves portable/native order, clipping, GUI scale, and Stack overlays, including Slot's native item phase.

Before allocation the device checks both scaled dimensions against the active driver's texture limit and the pixel count against the integer storage limit.
An oversized request reuses its last committed generation or remains transparent while other attachments proceed.
The next presentation reevaluates both limits.
After rendering, the device checks `NativeCanvasCapture.frameAvailable` and any snapshot extent before assigning a generation.
A declined capture or mismatched snapshot keeps the previous generation or stays transparent, while its lease still waits for its own fence.
A successful native render without a CPU snapshot remains visible and cannot supply a portable capture.

Allocation, capture and GUI consumption can finish at different times.

- Allocation needs its own fence because the backend can queue initialization before a producer returns a capture.
- The external image lease must survive the capture-completion fence.
- The owned target must survive a separate fence issued after the GUI consumes it.
  Older GUI implementations flush queued draws before fencing.
  Queued renderers issue the fence when they consume the draws, after extraction.

The newest GPU adapters use a common abstraction for OpenGL and Vulkan that keeps raw OpenGL out of shared contracts.
With a single host-owned command encoder, Minecraft's current submission includes allocation, capture, upload and GUI-completion fences.
Only terminal device teardown may explicitly submit that encoder before waiting for completion.

Screen removal stops bindings and input immediately, but a screen-independent render-thread registry polls retired GPU work without waiting.
Source replacement, resize, reattachment, reload, failed capture, failed GUI work, unsubmitted cancellation, and device shutdown follow the same ownership protocol.
Only device teardown after GUI queues have been discarded may wait for GPU completion; it may also submit recorded work as required.
Allocation, capture, or GUI-fence uncertainty quarantines affected resources until that teardown; cleanup failures preserve the primary exception and never return a permit before successful physical destruction.
On Vulkan, `close()` can request retirement before the backend destroys the textures and views.
These resources count against the target limit until the backend acknowledges destruction of every owned attachment.
Terminal cleanup drains the native destruction queue only after GPU completion and GUI discard.
Device shutdown rejects new screen attachments and source owners before invoking application cleanup callbacks, including reentrant attempts to install another screen.

Public provider, renderer, and capture obligations are in the [Canvas guide](../guides/canvas.md).
The [Canvas resource contract](../development/performance.md#canvas-source-and-target-retention) defines target permits, retained generations, and deterministic release checks.

## Direct sampled-image presentation

Fabric draws eligible `SampledImage` commands directly from a bounded texture cache on the device.
This avoids rasterizing a viewport-sized CPU image each time a tile moves.

The native cache key is the physical device generation and `DrawImage` referential identity.
Source and destination rectangles, clip, GUI scale, overlay state, and frame revision are deliberately excluded.
Pan and zoom may issue new destination geometry without another pixel copy or upload, player-marker movement cannot invalidate tile textures, and one replacement image uploads only that identity.
Unsupported commands retain their exact semantics through a tightly bounded portable fallback layer.
Exact axis-lookup adapters also admit horizontal, vertical and combined reflection with opaque-white tint and zero cutoff.
They reverse source endpoints before the original Float interpolation and encode the selected texels without changing source storage or native blending.
Non-identity tint and cutoff retain ordered CPU composition; the [performance evidence contract](performance-testkit.md#independent-sampled-image-gpu-and-cold-image-evidence) distinguishes their fallback cost from capacity and other unsupported causes.
Sampled fallback runs retain their original absolute Float source-mapping coordinates while writing only the visible physical region.
Moving a sampled run cannot reuse pixels calculated at another absolute origin solely because its translated geometry appears equal.

Active, initializing, retired, and physically releasing native entries count against explicit entry and byte limits.
Entries used by an extracted GUI frame remain pinned through the actual GUI-consumption fence.
Eviction first removes an unpinned least-recently-used cache entry, then transfers its native storage to device-owned retirement; failed destruction remains charged until terminal acknowledgement.
Screen release drops screen-owned image references immediately, while device shutdown completes submitted work and independently drains every retained native resource.

## World panel textures

A [Fabric world display](../guides/world-displays.md) renders a logical viewport into a texture before placing it in the level.
World panels use linear filtering to reduce shimmer along glyphs and borders during motion.
Each logical pixel occupies one texel, with a one-texel transparent border around the texture.
The visible size and anchor stay unchanged.
A full upload uses `4 × (width + 2) × (height + 2)` bytes of RGBA data.
The padded width and height must fit the graphics device's texture limit.
An oversized viewport is rejected before it consumes the definition.
Motion alone reuses the uploaded texture.
Strata skips frame preparation and uploads for back-facing panels and panels entirely outside the camera view unless they retain keyboard focus or a drag.
Anchor interpolation continues while hidden.
The next visible frame applies pending content changes.
When a logical pixel grows beyond roughly four screen pixels, the renderer narrows the blend across each edge to keep close-up text and borders sharp.
The transition is continuous and uses the same texture at all distances.
Detailed images with more than 1,024 horizontal color changes across distinct consecutive rows retain ordinary linear filtering to bound the amount of geometry.

The [world display GameTest](../../integration/shared/minecraft-fabric/canvas/common/src/gametest/kotlin/dev/s7a/strata/integration/minecraft/fabric/MinecraftWorldDisplayGameTest.kt) exercises the client adapter in a loaded level.

## Native verification

The [loaded-client tasks](../development/build.md#loaded-client-verification) independently compare native scenes, Fabric output, portable output, and server-backed interactions.
The [font gate](font-verification.md#acceptance-evidence) defines the additional evidence required for classified GPU differences.
Documentation rendering and its native acceptance are separate workflows described in [documentation maintenance](documentation.md).

## Fractional viewport boundaries

Core keeps integer clip commands for exact integer edges and emits `PushFractionalClip` for fractional edges.
The headless renderer intersects their physical coverage before painting, retaining each primitive's original source mapping.
The Minecraft partitioner uses conservative integer bounds only for allocation and visibility envelopes.
A direct sampled image wholly contained by fractional clips keeps its existing immutable texture cache and native path.
An image crossing a fractional boundary uses the existing bounded portable fallback with the original source and destination, avoiding source-UV cropping or resampling drift.
Opaque platform payloads crossing such boundaries are rejected during partition preflight rather than drawn with an expanded clip.
No frame history or additional image cache is introduced; static frames reuse their prepared layers.

Check coverage against an independent reference because both backends can round the same clip incorrectly.
The shared loaded-client scenario compares a three-quarter-scaled VirtualList with an independently defined integer reference, then requires 100 stable host frames without new preparation, rasterization, or upload.
Headless tests additionally mask an unclipped reference by physical pixel-center predicates across output scales 1-4, all portable primitive types, mixed nested clips, and empty or offscreen bounds.

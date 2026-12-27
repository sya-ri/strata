# Tiled images and navigation

Use `TiledImage` when a map, scan, or schematic is supplied as independently revisioned immutable image tiles.
The component observes the visible tile range, selects a usable resolution, and positions optional overlays in content coordinates.
The application supplies loading, decoding, retries, and domain data.

Start with the [compiled TiledImage example](../reference/components.md#tiled-image).
For a producer that emits one complete frame at a time, use [Canvas](canvas.md).
Provide a `TiledImageSource`, retain a caller-owned `PanZoomState`, and compose `panZoom` for pointer navigation.
The [API reference](https://gh.s7a.dev/strata/) defines the source and geometry types.

## Navigation state

`PanZoomState` is caller-owned navigation state.
The state stores a content-space center and a zoom multiplier over either a contain or cover fit scale, while the attached viewport publishes its current content bounds and logical size.
Multiple views can share the same center and zoom.
The first measured nonempty viewport supplies reference geometry for state operations and controls.
Other views resolve their own sizes and fit, clamping the shared center within their bounds.
If the reference viewport collapses or detaches, the next live view takes its place.
Empty allocations release all tile observations.
All state access and observer release stay on the thread that created the state.
Without a measured viewport, `metrics.geometryKnown` is false and coordinate conversion returns the input position.
The state keeps the last center and zoom, so navigation for the next view is free of the previous bounds.
Coordinate and scale arithmetic saturates at finite limits.
Observers may release subscriptions or write new navigation values.
Feedback coalesces to the latest snapshot and skips the feedback writers for the rest of that publication.
One observer failure does not prevent the remaining live observers from invalidating; the first failure escapes after all are attempted and the new metrics stay committed.

## Source geometry

The source instance, its nonempty half-open `LongRect` bounds and the finest-to-coarsest `TiledImageLevel` list define a generation.
Changing the declared geometry releases observations before requesting a new working set.
Replace the source instance to restart revision histories with unchanged geometry.
Every bound edge and mathematical axis midpoint must be exactly representable as a `Double` because navigation uses `DoubleOffset`.
A declaration with an empty or inexact extent, an invalid level sequence, or an overflowing edge tile reserves its preferred size but displays no tiles or overlays.
Correct the geometry and re-evaluate the declaration to restore the view.
The remote decoder rejects malformed geometry before allocating tile resources.

Each level declares an exact tile pixel size and a positive number of content units represented by one source pixel.
The tile content extent is the checked product of those values.
Each coarser tile content width and height is an aligned multiple of the preceding finer level, which keeps the level grids coherent while fallback layers overlap.
The grid origin is content coordinate zero; negative coordinates use mathematical floor division.
Ready images must exactly match their level and pixels outside finite source bounds are transparent.

The source returns a `StateSource<TiledImageTile>` for one `TiledImageTileId` without blocking on I/O, decoding, or rendering.
`Empty` means that the tile currently contributes no pixels; loading, retry, and failure presentation remain application responsibilities.
Callbacks may arrive on any thread and only enqueue newer revisions.
The retained component captures every active tile at the shared frame cutoff before committing any of them, so one returned frame never mixes pre-cutoff and post-cutoff observations.

## Working set and invalidation

The component observes visible tiles plus configured overscan and visible coarser fallbacks.
It reserves entry count and RGBA8 byte cost before replacing subscriptions, choosing a coarser level if the preferred set exceeds the budget.
Planning also limits each attachment to 65,536 observations.
If even the coarsest visible set without overscan cannot fit, the view releases its tiles and stays transparent until the next affordable plan.
A ready tile with the wrong dimensions acts as an empty tile until a newer revision arrives.
A tile whose projected rectangle exceeds floating-point range or collapses to zero contributes no pixels.

Pan, zoom, and resize change placement and level selection without changing ready image identities.
Tile revisions update their bindings; overlay movement changes only placement and paint.
Source replacement invalidates the generation.
Leaving the working set, replacement, detach, close, or failure releases observations without closing the externally owned source.
No historical offscreen cache is retained.
See the [working-set contract](../development/performance.md#tiled-image-working-set-cache) for exact accounting and cutoff rules.

## Painting and overlays

Ready fallback tiles paint as complete images from the coarsest subscribed level toward the selected level, with deterministic row-major order inside each level and one viewport clip.
Finer ready tiles cover their corresponding coarser output, while an empty fine tile leaves the best available coarser image visible.
Tiles keep their whole-image sampling and content-coordinate precision through placement.
Headless and Minecraft adapters consume the same portable commands.

The optional `TiledImageScope` positions fixed-size direct children with `Modifier.atContentPosition`.
A child without that modifier stays unplaced until it has a position.
Tiles and other positioned children keep drawing and receiving input.
Children share the image transform for placement, paint after tiles, and remain clipped to the viewport, but their own size does not scale with zoom.
Applications may pass either one fixed `DoubleOffset` or a `StateSource<DoubleOffset>` whose any-thread revisions commit at the frame cutoff and invalidate only overlay placement.
Moving a player marker through that source therefore leaves tile observations, immutable tile identities, and native tile uploads unchanged.
An interactive overlay that consumes a primary press prevents the later pan modifier from acquiring pointer capture.

`Modifier.panZoom` uses the generic captured-pointer contract.
A consumed primary press captures subsequent drag and matching release outside bounds and clips; cancel, removal, detach, close, window input reset, and failure end the gesture once.
If the modifier shrinks to zero width or height, the old drag stops moving the shared image even if the view reappears before release.
A `panZoom` modifier on a tiled image uses that view’s measured scale and fit for dragging, wheel zoom and pinch gestures.
Place the modifier inside padding or scaling modifiers so its bounds match the image viewport.
Independent controls use the reference viewport.
Zoom preserves the content coordinate under the pointer where the shared bounds allow it.

Rotation, tilt, inertia, multi-touch gestures, arbitrary subtree scaling, marker models, selection, route finding, and editing are outside the component contract.

## Presentation and reuse

Pan, zoom, resize, and overlay movement preserve ready image identities, allowing supported Fabric presenters to reuse uploaded pixels.
Portable correctness uses the same draw commands in headless and Minecraft rendering.
The [sampled-image cache contract](../development/performance.md#direct-sampled-image-texture-cache) owns native cache keys and limits; [rendering](../development/rendering.md) owns GUI-consumption fences and fallback order.

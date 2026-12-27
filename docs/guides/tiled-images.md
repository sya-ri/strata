# Tiled images and navigation

Use `TiledImage` for a map, scan or schematic whose regions can load and update independently.
Your application loads and decodes immutable tiles and handles retries.
Strata chooses which tiles to observe, positions them and clips the result.
For a single complete frame, use [Canvas](canvas.md).

## Draw two tiles and a marker

In this [Strata API](installation.md) example, two tiles meet at `x = 0`.
A tile has 32 by 32 pixels and each pixel spans two content units per axis, giving a tile size of 64 by 64 content units.

```kotlin
import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.TiledImage
import dev.s7a.strata.component.TiledImageLevel
import dev.s7a.strata.component.TiledImageSource
import dev.s7a.strata.component.TiledImageTile
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.panZoom
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.ui.UiDefinition

private class TwoTiles : TiledImageSource {
    private val pixels = IntSize(32, 32)
    override val bounds = LongRect(-64L, 0L, 64L, 64L)
    override val levels = listOf(TiledImageLevel(pixels, contentUnitsPerPixel = 2L))

    private val tiles =
        mapOf(
            TiledImageTileId(0, -1L, 0L) to solid(0xFF18B5A4.toInt()),
            TiledImageTileId(0, 0L, 0L) to solid(0xFFF5B942.toInt()),
        )

    override fun tile(id: TiledImageTileId): StateSource<TiledImageTile> = tiles.getValue(id)

    private fun solid(color: Int): StateSource<TiledImageTile> {
        val image = createDrawImage(pixels) { _, _ -> color }
        val snapshot = StateSnapshot(StateRevision(0L), TiledImageTile.Ready(image))
        return StateSource { StateSubscription(snapshot) {} }
    }
}

/** Marks the center of the left tile and lets the caller control navigation. */
internal fun tileMap(navigation: PanZoomState = PanZoomState()): UiDefinition {
    val source = TwoTiles()
    return UiDefinition("Two tiles") {
        TiledImage(
            source = source,
            state = navigation,
            size = IntSize(128, 64),
            modifier = Modifier.panZoom(navigation),
        ) {
            Spacer(
                Modifier
                    .size(6, 6)
                    .background(ArgbColor(0xFFFFFFFF.toInt()))
                    .atContentPosition(DoubleOffset(-32.0, 32.0)),
            )
        }
    }
}
```

On a [local client](screens-and-state.md#open-on-the-local-client), call `tileMap().open()` on the client thread.
Expect a teal left half, a gold right half and a white square centered on teal.
Zoom in over the square, then drag with the primary button.
The marker follows the content but stays six logical pixels wide.
For a larger grid and moving marker, see the [compiled example](../reference/components.md#tiled-image).

## Navigation state

Keep `PanZoomState` outside the screen callback and pass the same instance to `TiledImage` and `Modifier.panZoom`.
At zoom one, `PanZoomFit.Contain` fits all content and centers any spare space.
Choose `PanZoomFit.Cover` to fill the viewport and clip the excess.
Zoom multiplies that fit scale.

Create `val navigation = PanZoomState()` and call `tileMap(navigation).open()` on the client thread.
Once Strata has measured the 128 by 64 viewport, run these operations in order on the same thread.

| Operation on `navigation` | Result |
| --- | --- |
| `localToContent(DoubleOffset(63.0, 40.0))` | Content point `(-1, 40)` just left of the seam. |
| `zoomTo(2.0, DoubleOffset(32.0, 32.0))` | Double the scale around the marker's local position. |
| `centerOn(DoubleOffset(-32.0, 32.0))` | Center the marker and fill the view with the left tile. |
| `reset()` | Return to minimum zoom and center the map. |

`contentToLocal` converts in the opposite direction.
Before measurement or after the last viewport disappears, `metrics.geometryKnown` is false and both conversions return their input.
The state retains its center and zoom without the old bounds.
Extreme coordinates saturate at finite limits.

When several views share navigation, the first measured nonempty view supplies the reference geometry for these operations.
The next live view takes over if it collapses or detaches.
Each view clamps its own center using its size and fit.

Keep state access and observer release on the creating thread.
For runtime implementers, [`PanZoomState`](../../api/src/main/kotlin/dev/s7a/strata/component/PanZoomState.kt) describes how observers coalesce feedback and propagate failures after committing the metrics.

## Source geometry

### Find the tile for a point

The grid starts at content coordinate zero, even for maps with negative bounds.
Bounds include the left and top edges and exclude the right and bottom.
For `(-1, 40)` in the example, use floor division on each axis.

1. Divide by the tile span of 64.
   In Kotlin, `(-1L).floorDiv(64L)` gives column `-1` and `40L.floorDiv(64L)` gives row `0`.
   Request `TiledImageTileId(0, -1L, 0L)` at level zero.
2. Subtract the tile origin `(-64, 0)` to get `(63, 40)` inside the tile.
3. Divide by the two content units per pixel and round down to source pixel `(31, 20)`.

At `x = 0`, column zero begins.
At `x = 64`, the point lies outside this source.

### Add resolutions and load real images

List levels from finest to coarsest.
Multiply each tile pixel dimension by `contentUnitsPerPixel` to get the content extent.
Each coarser extent must be an aligned multiple of the preceding extent on both axes.
For an edge tile, supply the full declared pixel size and make pixels outside the bounds transparent.

Keep `tile(id)` nonblocking.
The example returns prebuilt snapshots at revision zero.
For asynchronous data, return a [state source](../reference/state-sources.md) with `TiledImageTile.Empty` while loading, then publish `TiledImageTile.Ready(image)` with a newer revision.
Repeated requests for an ID must see a consistent revision history.
Callbacks can queue updates from any thread.
All active tiles share the same [frame cutoff](../development/ui-sessions.md#local-and-external-state).

## Working set and invalidation

Each observed tile costs one entry and `width × height × 4` bytes, even while empty.
At 32 by 32 pixels, each tile in the example costs 4,096 bytes.
Both halves together need two entries and 8,192 bytes.
`TiledImageCachePolicy` counts visible tiles, the selected level's overscan margin and visible coarser fallbacks.
Each attachment can observe at most 65,536 tiles.

The preferred level is the coarsest where one source pixel spans at most one logical pixel, or the finest if none qualifies.
If the plan exceeds either limit, Strata tries coarser levels and finally the coarsest without overscan.

### Diagnose missing tiles

If the view reserves space but even the marker is missing, check for nonempty bounds and aligned levels.
Every edge and axis midpoint must be exactly representable as a `Double`.
Full edge tiles must fit in `Long` coordinates.
Invalid geometry hides tiles and overlays until corrected.
Remote decoding rejects it before resource allocation.

If tiles disappear as you zoom out, check `maxBytes` and `maxEntries`.
When even the coarsest visible set exceeds the budget, the view releases its observations until a plan fits.

For a single blurry or blank tile, check its level, dimensions and revision.
A wrong-sized image acts as `Empty` until the next publication.
A projected rectangle that collapses or overflows contributes no pixels.

## Painting and overlays

Ready tiles paint in row-major order from coarsest to finest under one viewport clip.
Empty fine tiles leave their fallback visible.
Each layer uses whole-image nearest sampling.

Position each direct child with `Modifier.atContentPosition` inside `TiledImageScope`.
Children paint after the tiles and remain clipped to the viewport.
A child without a position stays unplaced.
For a moving marker, supply a `StateSource<DoubleOffset>` instead of a fixed coordinate.
Updates commit at the frame cutoff and reposition the marker without replacing tiles or uploading them again.

Place `panZoom` inside padding or scaling modifiers so its bounds match the viewport.
Dragging, vertical scrolling and pinch gestures delivered by the host use that view's scale and fit.
Zoom preserves the pointed-to coordinate where bounds allow.
An overlay that consumes the press prevents pan capture.
Otherwise a captured drag continues outside the clip until release or [cancellation](modifiers.md#pointer-input-and-capture).
Collapsing either dimension ends the drag even if the view immediately reappears.

Your application handles marker models, selection, routing, editing, rotation, tilt, inertia and raw multi-touch recognition.

## Presentation and reuse

Keep source identity, bounds and levels stable while the same tile histories apply.
Changing geometry or replacing the source releases the old observations before opening new ones.
Replace the source when revisions restart even if geometry stays the same.

Pan, zoom and resize reuse the images of tiles that stay in the working set.
Leaving that set, an empty allocation, detachment, closure or failure releases observations without closing the application source.
Strata keeps no other offscreen history.

The [working-set rules](../development/performance.md#tiled-image-working-set-cache) describe which tiles stay in memory.
Headless and Minecraft use the same [portable drawing commands](../development/rendering.md).
On Fabric, the [upload cache](../development/performance.md#direct-sampled-image-texture-cache) also determines when a texture needs another upload.
The [API reference](https://strata.s7a.dev/api/) lists the available tile and navigation types.

# Canvas

Use `Canvas` to show one complete image at a time.
Choose [CPU frames](#cpu-sources) for portable output, including [headless tests](headless.md), or [native drawing](#native-textures-and-renderers) for an existing Fabric texture or renderer.
If parts of a large image load independently, use [TiledImage](tiled-images.md).

## CPU sources

This [Strata API](installation.md) example enlarges a three-by-two checkerboard to 96 by 64 logical pixels.

```kotlin
import dev.s7a.strata.component.Canvas
import dev.s7a.strata.component.canvasSource
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.ui.UiDefinition

/** Displays six enlarged source pixels in two rows. */
internal fun checkerboard(): UiDefinition {
    val teal = 0xFF18B5A4.toInt()
    val navy = 0xFF162C46.toInt()
    val pixels = intArrayOf(teal, navy, teal, navy, teal, navy)
    val image = createDrawImage(IntSize(3, 2), pixels)
    val source = canvasSource(image)
    return UiDefinition("Checkerboard") {
        Canvas(source = source, size = IntSize(96, 64))
    }
}
```

With a [local client presenter](screens-and-state.md#open-on-the-local-client), call `checkerboard().open()` on the client thread.
At the requested size, each square spans 32 logical pixels per side.
The top left is teal and the bottom left is navy.
See the [compiled Canvas example](../reference/components.md#canvas) for a translucent pixel over a background.

The six entries in `pixels` are straight, non-premultiplied `0xAARRGGBB` values in rows starting at the top left.
Pixel `(x, y)` is at `y * width + x`.
`createDrawImage` copies the array, so you can reuse it as soon as the call returns.

For unknown dimensions, `createDrawImageOrNull` checks the area before copying or generating pixels.
It returns `null` if the array length is wrong or the area exceeds `maxPixels` (16,777,216 by default).
A fixed `canvasSource(image)` requires a nonempty image.

Request a positive logical size with the same aspect ratio as the source to keep the pixels square.
If the parent allocates a different size, Canvas stretches the entire image to fit using nearest-neighbor sampling.
An empty allocation skips painting but keeps the binding.

### Update a running preview

If your decoder publishes a `StateSource<DrawImage>` called `frames`, replace the image construction with `val source = canvasSource(frames)`.
Create this source once outside the `UiDefinition` callback, as in the [API-only stream example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyCanvas.kt).

Publish a fresh immutable image for each update.
The [source](../reference/state-sources.md) can notify from any thread.
Timed and untimed host frames commit the latest queued revision before layout and paint.
Updates after the [frame cutoff](../development/ui-sessions.md#local-and-external-state) wait for another frame.
Changing the source dimensions only changes paint.
An empty image advances the revision while keeping the last usable pixels, or transparency before the first usable image.
To clear the preview, publish a transparent image such as `createDrawImage(IntSize(1, 1), intArrayOf(0))`.

The application owns the producer.
Each attachment opens its own binding and closes it on source replacement, suspension or removal.
A new source instance replaces the binding even when the pixels match.
If opening fails, the implementation must release any resources it acquired.

## Native textures and renderers

Import `canvasSource` from `dev.s7a.strata.runtime.minecraft.fabric` and call it on the Minecraft render thread.
The [native scene](../../integration/shared/minecraft-fabric/canvas/common/src/gametest/kotlin/dev/s7a/strata/integration/minecraft/fabric/MinecraftCanvasNativeExample.kt) combines both paths with clipping and overlays.
Its [source fixture](../../integration/shared/minecraft-fabric/canvas/common/src/gametest/kotlin/dev/s7a/strata/integration/minecraft/fabric/MinecraftCanvasTestFixture.kt) shows how to implement the providers.

If you already have a sampleable 2D RGBA8 texture with straight alpha, pass a `MinecraftCanvasTextureProvider`.
Keep the texture stable until Strata closes its lease after GPU capture.
Copy-source usage is optional.

To draw each frame yourself, pass a factory that creates a fresh `MinecraftCanvasRenderer` per attachment.
Set `depth = true` if the scene needs a depth buffer.
The cleared offscreen target, logical and physical sizes and frame time are available only during `render`.

The presenter requests output only after final layout for an actual presentation.
Measuring, replaying cached paint or running extra host frames never invokes the producer.
The renderer factory runs lazily after target reservation, including after a resource reload.
Strata manages GPU completion and renderer retirement.
Your application still owns the provider or factory.

### If the picture freezes or stays transparent

Check the source and physical destination axes against 32,768 pixels and any lower device limit.
The adapter normalizes row orientation and samples at pixel centers, including odd-sized targets.
A missing lease, incompatible or closed texture, incorrect extent, mismatched snapshot or oversized target skips the update.
The previous image and its matching snapshot remain available.
Before the first successful update the Canvas stays transparent.
Provider and driver exceptions propagate through the host failure path.

## Capture a presented frame

On the client thread, choose how to handle an incomplete presentation.

- `FabricMinecraftScreen.captureCanvasFrameOrNull()` returns `null` before presentation, after removal or when a native command lacks a usable snapshot.
- `FabricMinecraftScreen.captureCanvasFrame()` requires a complete portable command list and fails before returning partial output.

A rendered texture can be visible without a CPU snapshot.
Each requested Canvas needs a committed generation and an immutable snapshot of those exact pixels, even when it appears transparent.

- For a texture lease, match the source `size` and row `origin`.
  Strata scales and orients the snapshot just as it samples the texture.
- For a renderer, draw the full frame with the top row first and return a top-left snapshot at the target's physical size.

Polling the last presentation never schedules producer work, reads GPU pixels back or inserts placeholders.

Native images become `BlitImagePixels` commands with their logical destinations intact.
[Rasterize the commands](headless.md#choose-the-rendering-boundary) at the presentation's GUI scale to preserve physical texels.

## Input and boundaries

Canvas has no implicit pointer, keyboard or focus behavior.
Add [input modifiers](modifiers.md#pointer-input-and-capture) to handle gestures independently of image observation.

Keep HDR, multisampled and depth images out of the color source.
Use the borrowed offscreen target and leave the GUI framebuffer to the presenter.
The [API reference](https://strata.s7a.dev/api/) lists the provider and renderer signatures.
[Native presentation](../development/rendering.md#native-canvas-presentation) describes when the renderer runs and the [resource limits](../development/performance.md#canvas-source-and-target-retention) apply per attachment.

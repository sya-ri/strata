# Place a UI in the world

A `WorldDisplay` can mark a fixed point, move between points or follow an entity in a loaded Fabric client level.
For content that stays on the player's screen as the camera turns, use a [HUD](screens-and-state.md#categorize-screens-and-place-huds).

## Open a sign or an entity label

The `open` overloads for world displays live in the Fabric runtime.
Reusable UI declarations can still compile against `strata-api` alone.

1. Choose a build that includes `WorldDisplay`. The 0.4.2 and 0.4.3 tags predate this extension. To try it from source, [publish a local candidate](../development/build.md#packaging-and-publication-checks) and use the matching API and versioned Fabric runtime from that repository.
2. In the client module, add the runtime to `compileOnly` on unobfuscated targets or `modCompileOnly` on remapped targets. For a release that includes the extension, use the same `maven.modrinth:strata-ui` coordinate as the [runtime dependency](installation.md#fabric-client-and-server).
3. Install the matching runtime on the client and enter a world.

On the Minecraft client thread, import the Fabric `open` extension and pass the initial position or entity when opening a `UiDefinition`.
The anchor places the center of the viewport at a position in blocks.
At the default scale of 0.025 blocks per logical pixel, the 80 by 20 sign below spans two blocks by half a block at any GUI scale.

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3

internal fun sign(): WorldDisplay {
    val ui = UiDefinition { Column { Text("Platform 2") } }
    return ui.open(
        position = Vec3(10.5, 65.0, -3.5),
        viewport = IntSize(80, 20),
        style = WorldDisplayStyle(yaw = Angle.Fixed(180f)),
    )
}

internal fun label(target: Entity): WorldDisplay {
    val ui = UiDefinition { Column { Text("Follow me") } }
    return ui.open(
        entity = target,
        viewport = IntSize(80, 20),
        offset = Vec3(0.0, 2.5, 0.0),
        style = WorldDisplayStyle(yaw = Angle.FollowCamera, seeThrough = true, affectedByLight = false),
    )
}

internal fun attach(panel: WorldDisplay, target: Entity) {
    panel.follow(target, offset = Vec3(0.0, 2.5, 0.0))
}

internal fun park(panel: WorldDisplay) {
    panel.moveTo(Vec3(14.5, 65.0, -3.5), durationTicks = 20)
}

internal fun faceCamera(panel: WorldDisplay) {
    panel.style = panel.style.copy(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera)
}
```

## Move the panel or change its style

Keep the returned handle to move the same panel without recreating the UI or losing its state.
`moveTo` detaches from any entity and moves the panel in a straight line at constant speed over the specified number of client ticks.
The example takes about one second at normal speed and stops advancing while the game is paused.
Omit `durationTicks` or pass zero to move immediately.
`moveTo` rejects negative durations and non-finite coordinates without interrupting the current move.
Calling `moveTo` again during a move starts from the current interpolated position.
Calling `follow` cancels the move and attaches the panel to the supplied entity and offset.
Both operations preserve the viewport and style.

Read or replace `panel.style` on the Minecraft client thread while the panel is open.
Use `copy` to change selected settings or assign a new `WorldDisplayStyle` to replace them all.
The next world frame uses the new style without resetting UI state, changing the anchor or interrupting a move.

`follow` needs a live client entity in the current level.
If the target is invalid, the original anchor stays in place.
The panel uses the same interpolation as the rendered entity and adds the offset along world axes.
When following the player, it uses the camera clock in first person and the visible player model's clock in third person.
Turning the entity leaves the offset unchanged.

Adjust `blocksPerPixel` to change the physical size of the panel.
Leave room for a one-texel border on every edge when checking the device's maximum texture size.
An oversized viewport leaves the definition available for another attempt.
See [world panel rendering](../development/rendering.md#world-panel-textures) for upload costs, filtering and offscreen updates.

## Set the orientation and lighting

Set `yaw` and `pitch` independently, whether the center is stationary, moving or attached to an entity.
Both default to `Angle.Fixed(0f)`.
Use `panel.style = panel.style.copy(pitch = Angle.FollowCamera)` to change the tilt without changing the horizontal orientation.

| Orientation | `yaw` | `pitch` |
| --- | --- | --- |
| South-facing and level (default) | `Angle.Fixed()` | `Angle.Fixed()` |
| Turn horizontally and hold a downward tilt | `Angle.FollowCamera` | `Angle.Fixed(15f)` |
| Face north and follow the camera vertically | `Angle.Fixed(180f)` | `Angle.FollowCamera` |
| Face the camera on both axes | `Angle.FollowCamera` | `Angle.FollowCamera` |

Fixed angles use Minecraft degrees.
Zero yaw faces south and positive pitch tips the face downward.
Only the front face is visible and interactive.
For a fixed panel, point that face toward the player.

By default, terrain hides panels behind it and the panel samples block and sky light at its center.
With `seeThrough = true`, panels draw over terrain and clouds.
Transparent areas still show the world behind them.
Within each pass panels draw back to front by center depth, with newer panels on top at equal depth.
The native see-through shader bypasses the lightmap, so Strata applies local brightness as a grayscale tint.
Set `affectedByLight = false` for full brightness in either mode.

Panels display rasterizable content such as text, layouts, images and reactive values.
Native inventory item drawing and GPU canvases are unsupported.
Open and move panels on the Minecraft client thread.
On the same thread, call `close()` on the handle to remove a panel early.
Leaving the level or removing the tracked entity ends its lifetime automatically.

## Interact with a world panel

Set `interactionRange` on either world `open` overload to enable crosshair input within that distance in blocks from the camera.
Omitting it or passing zero keeps the panel display-only.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.world.phys.Vec3

internal fun dismissButton(position: Vec3): WorldDisplay {
    val ui = UiDefinition {
        Button("Dismiss", width = 80, modifier = Modifier.onActivate { close() })
    }
    return ui.open(
        position = position,
        viewport = IntSize(80, 20),
        style = WorldDisplayStyle(yaw = Angle.FollowCamera, pitch = Angle.FollowCamera),
        interactionRange = 6.0,
    )
}
```

Aim at the button within six blocks and activate it to dismiss the panel.
If it is visible but does not respond, check the range, which face is toward the camera and whether terrain blocks the ray.

### Overlapping panels and input capture

The crosshair hovers over the interactive panel that wins the hit test.
See-through panels take priority over ordinary panels, matching their overlay pass.
The nearest ordinary intersection wins, but among see-through panels the last one drawn wins, even where tilted panels cross.

The hit follows the rendered crosshair even when walking and camera effects shift the view.
Panels clipped at the camera's near or far plane cannot take a click from a visible panel.
The viewport is rectangular, including transparent pixels, and the most recently opened panel wins ties.
Terrain blocks the ray unless `seeThrough` is enabled.
Only the nearest ordinary hit needs a terrain check, even when multiple interactive panels overlap.

An unhandled press or scroll continues to gameplay.
A release-only listener still receives the release while targeted.
It cannot suppress a gameplay press that already started.
A handled press keeps the matching drag and release on that panel as the camera or panel moves.

Click a text field to edit it and press Escape to clear focus.
Opening a screen or losing window focus cancels interaction.
Click again to resume editing after returning to gameplay.
Callbacks can close the panel, but switching a world panel to a screen or HUD and changing the gameplay input policy are unsupported.

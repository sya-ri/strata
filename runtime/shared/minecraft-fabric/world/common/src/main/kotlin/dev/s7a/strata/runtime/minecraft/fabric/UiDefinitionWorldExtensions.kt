package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3

/**
 * Opens this one-shot definition as a world panel centered at [position].
 * Call on the Minecraft client thread in a loaded level. [viewport] is a positive logical pixel extent.
 * Its dimensions plus two border texels per axis must fit the graphics device's texture limit.
 * The front faces south by default. Configure each axis with [WorldDisplayStyle.Angle] in [style].
 * Set [interactionRange] to the maximum crosshair distance in blocks. Zero disables input.
 * Content must support rasterization. Screen input and pause settings have no effect.
 * Keep the returned [WorldDisplay] to move or close the panel.
 */
public fun UiDefinition.open(
    position: Vec3,
    viewport: IntSize,
    style: WorldDisplayStyle = WorldDisplayStyle(),
    interactionRange: Double = 0.0,
): WorldDisplay = FabricWorldDisplays.open(this, WorldAnchor(position), viewport, style, interactionRange)

/**
 * Opens a world panel following the interpolated origin of [entity] plus [offset] in world axes.
 * The panel still faces south by default. Entity movement and [style] orientation are independent.
 * The entity must belong to the current client level. The same viewport, [interactionRange] and ownership rules apply
 * as for a fixed panel. Use [WorldDisplay.follow] to change the target or offset later.
 */
public fun UiDefinition.open(
    entity: Entity,
    viewport: IntSize,
    offset: Vec3 = Vec3.ZERO,
    style: WorldDisplayStyle = WorldDisplayStyle(),
    interactionRange: Double = 0.0,
): WorldDisplay = FabricWorldDisplays.open(this, WorldAnchor(offset, entity), viewport, style, interactionRange)

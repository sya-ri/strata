package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.ui.UiDefinition
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3

/**
 * Consumes this definition as a passive world panel centered at [position] in the current client level.
 * [viewport] is a positive logical pixel extent. Only rasterizable UI content is supported.
 * Call on the client thread and close the returned handle there to remove the panel early.
 * Level replacement and disconnect close it automatically. Screen input and pause settings have no effect.
 */
public fun UiDefinition.displayInWorld(
    position: Vec3,
    viewport: IntSize,
    style: WorldDisplayStyle = WorldDisplayStyle(),
): AutoCloseable = FabricWorldDisplays.open(this, WorldAnchor(position), viewport, style)

/**
 * Follows the interpolated origin of [entity] plus [offset] in world axes, measured in blocks.
 * Removal of this exact client entity closes the display even if its numeric ID is reused.
 * The same viewport, ownership and rendering rules apply as for a fixed [displayInWorld] position.
 */
public fun UiDefinition.displayInWorld(
    entity: Entity,
    viewport: IntSize,
    offset: Vec3 = Vec3.ZERO,
    style: WorldDisplayStyle = WorldDisplayStyle(),
): AutoCloseable = FabricWorldDisplays.open(this, WorldAnchor(offset, entity), viewport, style)

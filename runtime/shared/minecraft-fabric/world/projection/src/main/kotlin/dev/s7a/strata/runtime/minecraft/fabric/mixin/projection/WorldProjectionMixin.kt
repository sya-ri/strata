package dev.s7a.strata.runtime.minecraft.fabric.mixin.projection

import dev.s7a.strata.runtime.minecraft.fabric.WORLD_PROJECTION_UPLOAD
import dev.s7a.strata.runtime.minecraft.fabric.WorldProjectionSource
import net.minecraft.client.renderer.GameRenderer
import org.joml.Matrix4f
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.Unique
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.ModifyArg

/**
 * The extracted camera omits walking, hurt and portal transforms that are applied before the world upload.
 * Copy the exact matrix on the render thread without changing the argument or reading a GPU buffer back.
 */
@Mixin(GameRenderer::class)
private class WorldProjectionMixin : WorldProjectionSource {
    @field:Unique
    override val strataWorldProjection: Matrix4f = Matrix4f()

    @Suppress("unused", "UnusedPrivateFunction") // Mixin calls this method at the native world projection upload.
    @ModifyArg(method = ["renderLevel"], at = [At(value = "INVOKE", target = WORLD_PROJECTION_UPLOAD)], index = 0, allow = 1)
    private fun strataReadProjection(projection: Matrix4f): Matrix4f {
        strataWorldProjection.set(projection)
        return projection
    }
}

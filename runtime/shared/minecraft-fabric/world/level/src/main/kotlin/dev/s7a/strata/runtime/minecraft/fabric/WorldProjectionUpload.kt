package dev.s7a.strata.runtime.minecraft.fabric

/**
 * Exact native upload receiving the final world projection in this renderer generation.
 */
internal const val WORLD_PROJECTION_UPLOAD: String =
    "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"

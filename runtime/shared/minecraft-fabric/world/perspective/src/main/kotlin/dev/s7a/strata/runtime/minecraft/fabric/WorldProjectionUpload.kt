package dev.s7a.strata.runtime.minecraft.fabric

/**
 * Exact native upload receiving the final world projection in this renderer generation.
 */
internal const val WORLD_PROJECTION_UPLOAD: String =
    "Lnet/minecraft/client/renderer/PerspectiveProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"

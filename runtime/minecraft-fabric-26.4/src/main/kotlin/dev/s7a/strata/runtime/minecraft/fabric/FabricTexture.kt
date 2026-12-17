package dev.s7a.strata.runtime.minecraft.fabric

import com.mojang.renderpearl.api.textures.GpuSampler
import com.mojang.renderpearl.api.textures.GpuTexture
import com.mojang.renderpearl.api.textures.GpuTextureView
import net.minecraft.client.renderer.texture.TextureHandle

/**
 * Non-owning native view. The Canvas or portable generation closes the underlying allocations.
 */
internal abstract class FabricTexture :
    TextureHandle,
    AutoCloseable {
    @JvmField
    protected var texture: GpuTexture? = null

    @JvmField
    protected var textureView: GpuTextureView? = null

    @JvmField
    protected var sampler: GpuSampler? = null

    override fun textureView(): GpuTextureView = checkNotNull(textureView)

    override fun sampler(): GpuSampler = checkNotNull(sampler)

    /**
     * Borrows the live view for this submission.
     */
    internal fun getTextureView(): GpuTextureView = textureView()

    /**
     * Borrows the device sampler for this submission.
     */
    internal fun getSampler(): GpuSampler = sampler()
}

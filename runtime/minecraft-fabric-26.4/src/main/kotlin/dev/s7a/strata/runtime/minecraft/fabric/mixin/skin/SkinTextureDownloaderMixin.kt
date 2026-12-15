package dev.s7a.strata.runtime.minecraft.fabric.mixin.skin

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.blaze3d.platform.NativeImage
import dev.s7a.strata.runtime.minecraft.fabric.DownloadedSkin
import dev.s7a.strata.runtime.minecraft.fabric.createPlayerSkinSnapshot
import net.minecraft.client.renderer.texture.ExternalTextureProvider
import net.minecraft.client.renderer.texture.SkinTextureDownloader
import net.minecraft.client.renderer.texture.TextureResources
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At

/**
 * Attaches immutable skin pixels before vanilla closes the only CPU image.
 */
@Mixin(SkinTextureDownloader::class)
private abstract class SkinTextureDownloaderMixin {
    @ModifyExpressionValue(
        method = ["lambda\$registerTextureInManager\$0"],
        at = [At(value = "NEW", target = "net/minecraft/client/renderer/texture/ExternalTextureProvider")],
    )
    private fun retainSkin(
        provider: ExternalTextureProvider,
        @Local(argsOnly = true) image: NativeImage,
        @Local resources: TextureResources,
    ): ExternalTextureProvider {
        if (image.width != 64 || image.height != 64) return provider
        val skin = DownloadedSkin(resources, createPlayerSkinSnapshot(image))
        return ExternalTextureProvider(skin, resources::dumpContents)
    }
}

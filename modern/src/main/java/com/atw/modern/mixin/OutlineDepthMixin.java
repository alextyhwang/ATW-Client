//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullSize;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The world's depth at the size of the outlines, while those are drawn, for {@link FullSize}. */
@Mixin(RenderTarget.class)
public class OutlineDepthMixin {
    @Inject(method = "getDepthTextureView", at = @At("RETURN"), cancellable = true)
    private void atw$depth(CallbackInfoReturnable<GpuTextureView> info) {
        GpuTextureView own = info.getReturnValue(), used = FullSize.depthFor(own);
        if (used != own) info.setReturnValue(used);
    }
}

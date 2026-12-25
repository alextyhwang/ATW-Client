//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.KeptShadow;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.List;
import net.irisshaders.iris.targets.RenderFramebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Another map to draw into, for {@link KeptShadow}. */
@Pseudo
@Mixin(value = RenderFramebuffer.class, remap = false)
public class IrisTargetsMixin {
    @Inject(method = "getColorViews", at = @At("RETURN"), cancellable = true)
    private void atw$colors(CallbackInfoReturnable<List<GpuTextureView>> info) {
        List<GpuTextureView> own = info.getReturnValue(), used = KeptShadow.instead(own);
        if (used != own) info.setReturnValue(used);
    }

    @Inject(method = "getDepthView", at = @At("RETURN"), cancellable = true)
    private void atw$depth(CallbackInfoReturnable<GpuTextureView> info) {
        GpuTextureView own = info.getReturnValue(), used = KeptShadow.instead(own);
        if (used != own) info.setReturnValue(used);
    }
}

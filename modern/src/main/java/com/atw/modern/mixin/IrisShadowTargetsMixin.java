//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.KeptShadow;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = ShadowRenderTargets.class, remap = false)
public class IrisShadowTargetsMixin {
    @Inject(method = "destroy", at = @At("HEAD"))
    private void atw$gone(CallbackInfo info) {
        KeptShadow.gone((ShadowRenderTargets) (Object) this);
    }
}

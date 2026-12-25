//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.GpuTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: the end of the shadow pass, for {@link GpuTime}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
public class GpuShadowMixin {
    @Inject(method = "renderShadows", at = @At("RETURN"), remap = false)
    private void atw$prepare(CallbackInfo info) { GpuTime.stage("prepare"); }
}

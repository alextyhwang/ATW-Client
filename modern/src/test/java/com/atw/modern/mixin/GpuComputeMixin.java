//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.GpuTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: a pack's computing between its passes, for {@link GpuTime}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.ComputeProgram", remap = false)
public class GpuComputeMixin {
    @Inject(method = "dispatch", at = @At("HEAD"), remap = false)
    private void atw$dispatch(CallbackInfo info) { GpuTime.pass("compute"); }
}

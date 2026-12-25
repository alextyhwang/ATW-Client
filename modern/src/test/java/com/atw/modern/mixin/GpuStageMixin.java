//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.GpuTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: which part of the frame Iris is in, for {@link GpuTime}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
public class GpuStageMixin {
    @Inject(method = "beginLevelRendering", at = @At("HEAD"), remap = false)
    private void atw$begin(CallbackInfo info) { GpuTime.stage("begin"); }

    @Inject(method = "renderShadows", at = @At("HEAD"), remap = false)
    private void atw$shadow(CallbackInfo info) { GpuTime.stage("shadow"); }

    @Inject(method = "renderShadows", at = @At("RETURN"), remap = false)
    private void atw$ground(CallbackInfo info) { GpuTime.stage("world"); }

    @Inject(method = "beginTranslucents", at = @At("HEAD"), remap = false)
    private void atw$deferred(CallbackInfo info) { GpuTime.stage("deferred"); }

    @Inject(method = "beginTranslucents", at = @At("RETURN"), remap = false)
    private void atw$water(CallbackInfo info) { GpuTime.stage("translucent"); }

    @Inject(method = "finalizeLevelRendering", at = @At("HEAD"), remap = false)
    private void atw$composite(CallbackInfo info) { GpuTime.stage("composite"); }

    @Inject(method = "finalizeLevelRendering", at = @At("RETURN"), remap = false)
    private void atw$after(CallbackInfo info) { GpuTime.stage("after"); }
}

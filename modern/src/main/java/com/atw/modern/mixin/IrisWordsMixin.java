//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullWords;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public class IrisWordsMixin {
    @Inject(method = "finalizeLevelRendering", at = @At("RETURN"))
    private void atw$finished(CallbackInfo info) {
        FullWords.finished(this);
    }
}

//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullSize;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public class IrisFrameMixin {
    @Inject(method = "finalizeLevelRendering", at = @At("RETURN"))
    private void atw$finished(CallbackInfo info) {
        FullSize.finished((IrisRenderingPipeline) (Object) this);
    }
}

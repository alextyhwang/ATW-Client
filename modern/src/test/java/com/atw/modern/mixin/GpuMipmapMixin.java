//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.GpuTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: smaller copies of a pack's pictures, for {@link GpuTime}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.targets.RenderTarget", remap = false)
public class GpuMipmapMixin {
    @Inject(method = "generateMipmaps", at = @At("HEAD"), remap = false)
    private void atw$mipmaps(CallbackInfo info) { GpuTime.pass("mipmaps"); }
}

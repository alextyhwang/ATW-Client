//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.Bench;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: how many draws a frame hands to the graphics chip, whatever the backend. A call that draws many at once counts as one. */
@Mixin(targets = "com.mojang.renderpearl.frontend.FrontendRenderPass")
public abstract class DrawCountMixin {
    @Inject(method = {"draw", "drawIndexed", "drawIndirect", "drawIndexedIndirect", "drawMultipleIndexed"}, at = @At("HEAD"))
    private void atw$draw(CallbackInfo info) { Bench.draws++; }
}

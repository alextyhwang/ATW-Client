package com.atw.modern.mixin;

import com.atw.modern.test.Cost;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: times each control. */
@Mixin(AbstractWidget.class)
public class CostMixin {
    //#if MC >= 260100
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    //#else
    @Inject(method = "render", at = @At("HEAD"))
    //#endif
    private void atw$enter(CallbackInfo info) {
        Cost.enter();
    }

    //#if MC >= 260100
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    //#else
    @Inject(method = "render", at = @At("RETURN"))
    //#endif
    private void atw$leave(CallbackInfo info) {
        Cost.leave();
    }
}

package com.atw.modern.mixin;

import com.atw.modern.game.FirstFrames;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only in test jars: with -Datw.slowStart=MS every startup frame stays that long, so that it can be photographed. */
@Mixin(value = FirstFrames.class, remap = false)
public class SlowStartMixin {
    @Inject(method = "paint", at = @At("RETURN"), remap = false)
    private static void atw$slow(int width, int height, CallbackInfoReturnable<Boolean> info) {
        try {
            Thread.sleep(Integer.getInteger("atw.slowStart", 0));
        } catch (InterruptedException ended) {
            Thread.currentThread().interrupt();
        }
    }
}

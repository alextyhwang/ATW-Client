package com.atw.modern.mixin;

import com.atw.modern.game.Early;
import net.minecraft.CrashReport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CrashReport.class)
public class CrashReportMixin {
    @Inject(method = "preload", at = @At("HEAD"), cancellable = true)
    private static void atw$aside(CallbackInfo info) {
        if (Early.aside(CrashReport::preload)) info.cancel();
    }
}

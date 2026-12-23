package com.atw.modern.mixin;

import com.atw.modern.test.Bench;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: tells the benchmark when a frame starts. */
@Mixin(Minecraft.class)
public class FrameMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void atw$frame(boolean render, CallbackInfo info) {
        Bench.frame();
    }
}

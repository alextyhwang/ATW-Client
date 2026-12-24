package com.atw.modern.mixin;

import com.atw.modern.game.Turns;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Our lists want the wheel as it came. */
@Mixin(MouseHandler.class)
public class WheelMixin {
    @Inject(method = "onScroll", at = @At("HEAD"))
    private void atw$turn(long window, double across, double up, CallbackInfo info) { Turns.arrive(up); }

    @Inject(method = "onScroll", at = @At("RETURN"))
    private void atw$turned(long window, double across, double up, CallbackInfo info) { Turns.gone(); }
}

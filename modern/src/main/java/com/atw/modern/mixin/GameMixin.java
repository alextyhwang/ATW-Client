package com.atw.modern.mixin;

import com.atw.modern.Atw;
import com.atw.modern.Config;
import com.atw.modern.game.Early;
import com.atw.modern.game.FirstFrames;
import com.atw.modern.game.Mc;
import com.atw.modern.menu.AtwScreen;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 11800
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#endif

@Mixin(Minecraft.class)
public class GameMixin {
    @Shadow
    protected int missTime;

    @Inject(method = "runTick", at = @At("HEAD"))
    private void atw$frame(boolean render, CallbackInfo info) {
        FirstFrames.over();
        Atw.frame();
        Early.frame(Mc.mc().level != null || Mc.screen() instanceof AtwScreen);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void atw$tick(CallbackInfo info) {
        Atw.tick();
    }

    //#if MC >= 11800
    @Inject(method = "startAttack", at = @At("RETURN"))
    private void atw$noHitDelay(CallbackInfoReturnable<Boolean> info) {
    //#else
    @Inject(method = "startAttack", at = @At("RETURN"))
    private void atw$noHitDelay(CallbackInfo info) {
    //#endif
        if (Config.get().noHitDelay && missTime == 10) missTime = 0;
    }
}

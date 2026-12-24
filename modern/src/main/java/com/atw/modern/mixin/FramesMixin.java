package com.atw.modern.mixin;

import com.atw.modern.game.Turns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Menus without a world get 60 frames a second from the game. While a list moves there, they get what the screen can show. */
//#if MC >= 12102
@Mixin(com.mojang.blaze3d.platform.FramerateLimitTracker.class)
//#else
@Mixin(net.minecraft.client.Minecraft.class)
//#endif
public abstract class FramesMixin {
    //#if MC >= 12102
    @org.spongepowered.asm.mixin.Shadow
    private int framerateLimit;
    //#endif

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void atw$frames(CallbackInfoReturnable<Integer> info) {
        //#if MC >= 12102
        int own = framerateLimit;
        //#else
        int own = com.atw.modern.game.Mc.mc().getWindow().getFramerateLimit();
        //#endif
        int limit = info.getReturnValue(), now = Turns.frames(limit, own);
        if (now != limit) info.setReturnValue(now);
    }
}

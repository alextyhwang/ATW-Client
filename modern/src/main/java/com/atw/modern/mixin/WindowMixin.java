package com.atw.modern.mixin;

import com.atw.modern.game.FirstFrames;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The first moment that says how large our loading screen will be. */
@Mixin(Window.class)
public abstract class WindowMixin {
    @Shadow
    public abstract int getWidth();

    @Shadow
    public abstract int getHeight();

    @Shadow
    public abstract int getScreenWidth();

    @Inject(method = "<init>", at = @At("TAIL"))
    private void atw$opened(CallbackInfo info) {
        FirstFrames.opened(getWidth(), getHeight(), getScreenWidth());
    }
}

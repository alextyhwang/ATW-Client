//#only MC >= 260200 && MC < 260300
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** From 26.3 on the game says itself that it is drawing the world. For {@link Copies}. */
@Mixin(GameRenderer.class)
public class CopyLevelMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void atw$world(CallbackInfo info) { Copies.level = true; }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void atw$done(CallbackInfo info) { Copies.level = false; }
}

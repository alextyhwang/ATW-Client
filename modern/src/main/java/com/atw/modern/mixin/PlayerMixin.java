package com.atw.modern.mixin;

import com.atw.modern.feature.SafeWalk;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public class PlayerMixin {
    @Inject(method = "isStayingOnGroundSurface", at = @At("HEAD"), cancellable = true)
    private void atw$safeWalk(CallbackInfoReturnable<Boolean> info) {
        if (SafeWalk.holds(this)) info.setReturnValue(true);
    }
}

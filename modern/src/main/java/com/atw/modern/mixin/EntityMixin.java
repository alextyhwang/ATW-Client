package com.atw.modern.mixin;

import com.atw.modern.feature.Outline;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityMixin {
    //#if MC >= 11700
    @Inject(method = "isCurrentlyGlowing", at = @At("HEAD"), cancellable = true)
    //#else
    @Inject(method = "isGlowing", at = @At("HEAD"), cancellable = true)
    //#endif
    private void atw$glow(CallbackInfoReturnable<Boolean> info) {
        if (Outline.glows(this)) info.setReturnValue(true);
    }

    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void atw$color(CallbackInfoReturnable<Integer> info) {
        if (Outline.glows(this)) info.setReturnValue(Outline.color(this));
    }
}

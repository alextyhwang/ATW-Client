package com.atw.modern.mixin;

import com.atw.modern.feature.Sparks;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public class SwirlMixin {
    @Inject(method = "tickEffects", at = @At("HEAD"))
    private void atw$swirls(CallbackInfo info) { Sparks.swirls((LivingEntity) (Object) this); }

    @Inject(method = "tickEffects", at = @At("RETURN"))
    private void atw$swirlsDone(CallbackInfo info) { Sparks.swirlsDone((LivingEntity) (Object) this); }
}

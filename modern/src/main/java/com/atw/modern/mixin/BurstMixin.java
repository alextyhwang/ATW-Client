package com.atw.modern.mixin;

import com.atw.modern.feature.Sparks;
import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TrackingEmitter.class)
public class BurstMixin {
    @Shadow @Final private ParticleOptions particleType;

    @Inject(method = "tick", at = @At("HEAD"))
    private void atw$burst(CallbackInfo info) { Sparks.burst(particleType); }

    @Inject(method = "tick", at = @At("RETURN"))
    private void atw$burstDone(CallbackInfo info) { Sparks.burstDone(); }
}

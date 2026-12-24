package com.atw.modern.mixin;

import com.atw.modern.feature.Sparks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Where the game drops particles by distance and setting. */
//#if MC >= 12109
@Mixin(net.minecraft.client.multiplayer.ClientLevel.class)
//#else
@Mixin(net.minecraft.client.renderer.LevelRenderer.class)
//#endif
public class SparkMixin {
    //#if MC >= 12109
    @ModifyVariable(method = "doAddParticle", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    //#else
    @ModifyVariable(method = "addParticleInternal(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)Lnet/minecraft/client/particle/Particle;", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    //#endif
    private boolean atw$past(boolean own) { return Sparks.past(own); }
}

//#only MC >= 12109
package com.atw.modern.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game draws the outline of an invisible player twice, once in plain white and then in its color on top.
 * ImmediatelyFast draws the plain one last, so both get the color.
 */
@Mixin(LivingEntityRenderer.class)
public class InvisibleTintMixin {
    @Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
    private void atw$tint(LivingEntityRenderState state, CallbackInfoReturnable<Integer> info) {
        if (state.isInvisible && state.isInvisibleToPlayer && state.outlineColor != 0) info.setReturnValue(state.outlineColor);
    }
}

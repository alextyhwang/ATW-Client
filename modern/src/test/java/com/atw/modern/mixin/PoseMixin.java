//#only MC == 260401 || MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.test.Hands;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: {@link Hands#pose}. */
@Mixin(AvatarRenderer.class)
public class PoseMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void atw$pose(Avatar who, AvatarRenderState state, float part, CallbackInfo info) { Hands.pose(state); }
}

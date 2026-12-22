package com.atw.modern.mixin;

import com.atw.modern.game.Looks;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#if MC >= 12109
import net.minecraft.world.entity.player.PlayerSkin;
//#elif MC >= 12002
import net.minecraft.client.resources.PlayerSkin;
//#else
import net.minecraft.resources.ResourceLocation;
//#endif

/** A skin or cape changed on the Skin page shows on ourselves right away. */
@Mixin(AbstractClientPlayer.class)
public class LooksMixin {
    //#if MC >= 12002
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void atw$look(CallbackInfoReturnable<PlayerSkin> info) {
        if (Looks.changed(this)) info.setReturnValue(Looks.with(info.getReturnValue()));
    }
    //#else
    @Inject(method = "getSkinTextureLocation", at = @At("RETURN"), cancellable = true)
    private void atw$skin(CallbackInfoReturnable<ResourceLocation> info) {
        if (Looks.changed(this) && Looks.skin != null) info.setReturnValue((ResourceLocation) Looks.skin);
    }

    @Inject(method = "getCloakTextureLocation", at = @At("RETURN"), cancellable = true)
    private void atw$cape(CallbackInfoReturnable<ResourceLocation> info) {
        if (Looks.changed(this) && Looks.capeChanged) info.setReturnValue((ResourceLocation) Looks.cape);
    }

    @Inject(method = "getModelName", at = @At("RETURN"), cancellable = true)
    private void atw$arms(CallbackInfoReturnable<String> info) {
        if (Looks.changed(this) && Looks.skin != null) info.setReturnValue(Looks.slim ? "slim" : "default");
    }
    //#endif
}

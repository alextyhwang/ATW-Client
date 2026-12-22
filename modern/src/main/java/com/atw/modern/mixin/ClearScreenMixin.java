//#only MC < 12102
package com.atw.modern.mixin;

import com.atw.modern.cit.Cit;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Until 1.21.1 most screens are drawn without blending, which makes the light ground of the ATW pack's clear screens solid.
 * Later versions blend every picture of the interface; with that pack on, these do as well.
 */
//#if MC >= 12000
@Mixin(net.minecraft.client.gui.GuiGraphics.class)
//#else
@Mixin(net.minecraft.client.gui.GuiComponent.class)
//#endif
public class ClearScreenMixin {
    //#if MC >= 12000
    @Inject(method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V", at = @At("HEAD"))
    private void atw$blend(CallbackInfo info) {
    //#elif MC >= 11903
    @Inject(method = "innerBlit(Lorg/joml/Matrix4f;IIIIIFFFF)V", at = @At("HEAD"))
    private static void atw$blend(CallbackInfo info) {
    //#else
    @Inject(method = "innerBlit(Lcom/mojang/math/Matrix4f;IIIIIFFFF)V", at = @At("HEAD"))
    private static void atw$blend(CallbackInfo info) {
    //#endif
        if (Cit.title >= 0) RenderSystem.enableBlend();
    }
}

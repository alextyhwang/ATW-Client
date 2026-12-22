//#only MC < 12102
package com.atw.modern.mixin;

import com.atw.modern.cit.Cit;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Until 1.21.1 screens are drawn without blending, which makes the light ground of the ATW pack's clear screens solid. */
@Mixin(AbstractContainerScreen.class)
public class ClearScreenMixin {
    //#if MC >= 12002
    @Inject(method = "renderBackground", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;renderBg(Lnet/minecraft/client/gui/GuiGraphics;FII)V"))
    //#elif MC >= 12000
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;renderBg(Lnet/minecraft/client/gui/GuiGraphics;FII)V"))
    //#else
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;renderBg(Lcom/mojang/blaze3d/vertex/PoseStack;FII)V"))
    //#endif
    private void atw$blend(CallbackInfo info) {
        if (Cit.title < 0) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }
}

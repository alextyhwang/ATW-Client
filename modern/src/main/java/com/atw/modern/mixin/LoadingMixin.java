package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.modern.menu.Menus;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif

/** Our loading screen over the game's, which keeps doing the loading. */
@Mixin(LoadingOverlay.class)
public class LoadingMixin {
    @Shadow
    private float currentProgress;
    @Shadow
    private long fadeOutStart;

    //#if MC >= 260400
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void atw$loading(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void atw$loading(GuiGraphicsExtractor g, int x, int y, float partial, CallbackInfo info) {
    //#elif MC >= 12000
    @Inject(method = "render", at = @At("TAIL"))
    private void atw$loading(GuiGraphics g, int x, int y, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "render", at = @At("TAIL"))
    private void atw$loading(PoseStack g, int x, int y, float partial, CallbackInfo info) {
    //#endif
        Menus.loading(this, new Canvas(g), currentProgress, fadeOutStart != -1);
    }
}

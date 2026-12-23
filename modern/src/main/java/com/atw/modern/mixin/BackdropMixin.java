package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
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

/** The menus' background behind Minecraft's screens, for the panorama, the dirt and the dark shade in a world. */
@Mixin(Screen.class)
public class BackdropMixin {
    //#if MC >= 260100
    //#if MC >= 260400
    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void atw$panorama(GuiGraphicsExtractor g, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#else
    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void atw$panorama(GuiGraphicsExtractor g, float partial, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#endif

    @Inject(method = "extractBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void atw$backdrop(GuiGraphicsExtractor g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }

    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
    private void atw$shade(GuiGraphicsExtractor g, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#elif MC >= 12106
    @Inject(method = "renderPanorama", at = @At("HEAD"), cancellable = true)
    private void atw$panorama(GuiGraphics g, float partial, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }

    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void atw$backdrop(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }

    @Inject(method = "renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At("HEAD"), cancellable = true)
    private void atw$shade(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#elif MC >= 12005
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void atw$backdrop(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }

    // Loading messages call the parts on their own.
    @Inject(method = "renderPanorama", at = @At("HEAD"), cancellable = true)
    private void atw$panorama(GuiGraphics g, float partial, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }

    //#if MC >= 12102
    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void atw$blur(CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#else
    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void atw$blur(float partial, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#endif

    @Inject(method = "renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At("HEAD"), cancellable = true)
    private void atw$shade(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }
    //#elif MC >= 12000
    //#if MC >= 12002
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void atw$backdrop(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }
    //#else
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void atw$backdrop(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }
    //#endif

    @Inject(method = "renderDirtBackground", at = @At("HEAD"), cancellable = true)
    private void atw$dirt(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }
    //#elif MC >= 11904
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void atw$backdrop(PoseStack g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }

    @Inject(method = "renderDirtBackground", at = @At("HEAD"), cancellable = true)
    private void atw$dirt(PoseStack g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }
    //#else
    @Inject(method = "renderBackground(Lcom/mojang/blaze3d/vertex/PoseStack;I)V", at = @At("HEAD"), cancellable = true)
    private void atw$backdrop(PoseStack g, int offset, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }

    @Inject(method = "renderDirtBackground", at = @At("HEAD"), cancellable = true)
    private void atw$dirt(int offset, CallbackInfo info) {
        if (GameButtons.background(new Canvas(new PoseStack()), (Screen) (Object) this)) info.cancel();
    }
    //#endif
}

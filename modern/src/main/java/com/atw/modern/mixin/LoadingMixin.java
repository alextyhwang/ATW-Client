package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.FirstFrames;
import com.atw.modern.menu.Menus;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.spongepowered.asm.mixin.Final;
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

/** Our loading screen over the game's, which keeps doing the loading. The first one never gets here, see {@link FirstFrames}. */
@Mixin(LoadingOverlay.class)
public class LoadingMixin {
    @Shadow
    private float currentProgress;
    @Shadow
    private long fadeOutStart;
    @Shadow
    @Final
    private ReloadInstance reload;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void atw$loads(CallbackInfo info) {
        FirstFrames.loads(reload);
    }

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
        com.atw.rebrand.skin.Loading.step(com.atw.modern.game.Steps.of(reload));
        Menus.loading(this, new Canvas(g), currentProgress, fadeOutStart != -1);
    }
}

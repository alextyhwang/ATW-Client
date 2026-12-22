//#only MC >= 11904
package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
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

/** Creating a world has a background of its own. */
@Mixin(CreateWorldScreen.class)
public class CreateWorldMixin {
    //#if MC >= 260100
    @Inject(method = "extractMenuBackground", at = @At("HEAD"), cancellable = true)
    private void atw$shade(GuiGraphicsExtractor g, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#elif MC >= 12005
    @Inject(method = "renderMenuBackground", at = @At("HEAD"), cancellable = true)
    private void atw$shade(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.covers((Screen) (Object) this)) info.cancel();
    }
    //#elif MC >= 12000
    @Inject(method = "renderDirtBackground", at = @At("HEAD"), cancellable = true)
    private void atw$dirt(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }
    //#else
    @Inject(method = "renderDirtBackground", at = @At("HEAD"), cancellable = true)
    private void atw$dirt(PoseStack g, CallbackInfo info) {
        if (GameButtons.background(new Canvas(g), (Screen) (Object) this)) info.cancel();
    }
    //#endif
}

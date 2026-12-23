package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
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

/** Checkboxes. The game draws the words beside them. */
@Mixin(Checkbox.class)
public class CheckboxMixin {
    @Shadow
    private boolean selected;

    //#if MC >= 260400
    @Inject(method = "extractContents", at = @At("TAIL"))
    private void atw$box(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractContents", at = @At("TAIL"))
    private void atw$box(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 12111
    @Inject(method = "renderContents", at = @At("TAIL"))
    private void atw$box(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 12000
    @Inject(method = "renderWidget", at = @At("TAIL"))
    private void atw$box(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 11904
    @Inject(method = "renderWidget", at = @At("TAIL"))
    private void atw$box(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "renderButton", at = @At("TAIL"))
    private void atw$box(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        //#if MC >= 12003
        int size = 17;
        //#else
        int size = 20;
        //#endif
        GameButtons.checkbox(new Canvas(g), (AbstractWidget) (Object) this, selected, size);
    }
}

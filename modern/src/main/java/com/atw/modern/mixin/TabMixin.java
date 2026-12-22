//#only MC >= 11904
package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.TabButton;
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

/** The tabs above the newer create world screen. */
//#if MC >= 260200
@Mixin(net.minecraft.client.gui.components.tabs.MenuTabBar.MenuTabButton.class)
//#else
@Mixin(TabButton.class)
//#endif
public class TabMixin {
    //#if MC >= 260400
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$tab(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$tab(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 12000
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void atw$tab(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void atw$tab(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        TabButton tab = (TabButton) (Object) this;
        Canvas canvas = new Canvas(g);
        if (!GameButtons.tab(canvas, tab, tab.isSelected())) return;
        //#if MC >= 12111
        if (tab.isHovered()) canvas.pointer(tab.isActive(), false);
        //#endif
        info.cancel();
    }
}

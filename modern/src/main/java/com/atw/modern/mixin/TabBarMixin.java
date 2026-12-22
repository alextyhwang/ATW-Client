//#only MC >= 11904
package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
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

/** The bar behind the tabs: the darker panel instead of black and a line. */
//#if MC >= 260200
@Mixin(net.minecraft.client.gui.components.tabs.MenuTabBar.class)
//#else
@Mixin(TabNavigationBar.class)
//#endif
public class TabBarMixin {
    //#if MC >= 260400
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$bar(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260200
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$bar(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$bar(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 12000
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void atw$bar(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void atw$bar(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        TabNavigationBar bar = (TabNavigationBar) (Object) this;
        if (!GameButtons.header(new Canvas(g), Canvas.width(), 24)) return;
        for (GuiEventListener tab : bar.children()) if (tab instanceof AbstractWidget) {
            //#if MC >= 260400
            ((AbstractWidget) tab).extractRenderState(g);
            //#elif MC >= 260100
            ((AbstractWidget) tab).extractRenderState(g, mx, my, partial);
            //#else
            ((AbstractWidget) tab).render(g, mx, my, partial);
            //#endif
        }
        info.cancel();
    }
}

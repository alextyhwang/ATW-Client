package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.AbstractSelectionList;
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

/** World, server, key and option lists: a darker panel instead of dirt, and no lines above and below. */
@Mixin(AbstractSelectionList.class)
public abstract class ListMixin {
    //#if MC >= 12005
    //#if MC >= 260100
    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void atw$panel(GuiGraphicsExtractor g, CallbackInfo info) {
    //#else
    @Inject(method = "renderListBackground", at = @At("HEAD"), cancellable = true)
    private void atw$panel(GuiGraphics g, CallbackInfo info) {
    //#endif
        AbstractSelectionList<?> list = (AbstractSelectionList<?>) (Object) this;
        if (GameButtons.list(new Canvas(g), list.getX(), list.getY(), list.getWidth(), list.getHeight())) info.cancel();
    }

    //#if MC >= 260100
    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void atw$lines(GuiGraphicsExtractor g, CallbackInfo info) {
    //#else
    @Inject(method = "renderListSeparators", at = @At("HEAD"), cancellable = true)
    private void atw$lines(GuiGraphics g, CallbackInfo info) {
    //#endif
        if (GameButtons.covers(com.atw.modern.game.Mc.screen())) info.cancel();
    }
    //#else
    @Shadow
    private boolean renderBackground;
    //#if MC < 12002
    @Shadow
    private boolean renderTopAndBottom;
    //#endif
    //#if MC < 12003
    @Shadow
    protected int x0;
    @Shadow
    protected int x1;
    @Shadow
    protected int y0;
    @Shadow
    protected int y1;
    //#endif
    private boolean atw$ours, atw$edges;

    /** The game's own switches turn its dirt off for this frame. */
    //#if MC >= 12003
    @Inject(method = "renderWidget", at = @At("HEAD"))
    private void atw$panel(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
        AbstractSelectionList<?> list = (AbstractSelectionList<?>) (Object) this;
        int x0 = list.getX(), y0 = list.getY(), x1 = list.getRight(), y1 = list.getBottom();
    //#elif MC >= 12000
    @Inject(method = "render", at = @At("HEAD"))
    private void atw$panel(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "render", at = @At("HEAD"))
    private void atw$panel(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        Canvas canvas = new Canvas(g);
        atw$ours = renderBackground && GameButtons.list(canvas, x0, y0, x1 - x0, y1 - y0);
        if (!atw$ours) return;
        renderBackground = false;
        //#if MC < 12002
        atw$edges = renderTopAndBottom;
        renderTopAndBottom = false;
        //#endif
        //#if MC < 11904
        // Without the dirt above and below, rows have to end at the edge.
        canvas.clip(x0, y0, x1, y1);
        //#endif
    }

    //#if MC < 11904
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/AbstractSelectionList;getMaxScroll()I"))
    private void atw$rowsDone(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
        if (atw$ours) new Canvas(g).unclip();
    }
    //#endif

    //#if MC >= 12003
    @Inject(method = "renderWidget", at = @At("RETURN"))
    private void atw$back(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 12000
    @Inject(method = "render", at = @At("RETURN"))
    private void atw$back(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "render", at = @At("RETURN"))
    private void atw$back(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        if (!atw$ours) return;
        renderBackground = true;
        //#if MC < 12002
        renderTopAndBottom = atw$edges;
        //#endif
    }
    //#endif
}

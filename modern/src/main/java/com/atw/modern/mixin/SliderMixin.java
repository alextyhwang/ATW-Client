package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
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

/** Sliders: a groove, the raised handle and the words across both. */
@Mixin(AbstractSliderButton.class)
public class SliderMixin {
    @Shadow
    protected double value;
    //#if MC >= 12109
    @Shadow
    private boolean dragging;
    //#endif

    //#if MC >= 11904
    //#if MC >= 260400
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$slider(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$slider(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#elif MC >= 12000
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void atw$slider(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void atw$slider(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        AbstractWidget slider = (AbstractWidget) (Object) this;
        Canvas canvas = new Canvas(g);
        if (!GameButtons.slider(canvas, slider, value)) return;
        //#if MC >= 12109
        if (slider.isHovered()) canvas.pointer(true, dragging);
        //#endif
        info.cancel();
    }
    //#else
    @Inject(method = "renderBg", at = @At("HEAD"), cancellable = true)
    private void atw$handle(PoseStack g, net.minecraft.client.Minecraft mc, int mx, int my, CallbackInfo info) {
        if (GameButtons.handle((AbstractWidget) (Object) this, value)) info.cancel();
    }
    //#endif
}

//#only MC >= 11900
package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.AbstractWidget;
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
//#if MC >= 12104
import net.minecraft.client.gui.components.AbstractTextAreaWidget;
//#else
import net.minecraft.client.gui.components.AbstractScrollWidget;
//#endif

/** Text fields of several lines. */
//#if MC >= 12104
@Mixin(AbstractTextAreaWidget.class)
//#else
@Mixin(AbstractScrollWidget.class)
//#endif
public class TextAreaMixin {
    //#if MC >= 260100
    @Inject(method = "extractBorder", at = @At("HEAD"), cancellable = true)
    private void atw$recess(GuiGraphicsExtractor g, int x, int y, int width, int height, CallbackInfo info) {
    //#elif MC >= 12000
    @Inject(method = "renderBorder", at = @At("HEAD"), cancellable = true)
    private void atw$recess(GuiGraphics g, int x, int y, int width, int height, CallbackInfo info) {
    //#else
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void atw$recess(PoseStack g, CallbackInfo info) {
    //#endif
        AbstractWidget area = (AbstractWidget) (Object) this;
        //#if MC < 12000
        int x = com.atw.modern.game.Mc.x(area), y = com.atw.modern.game.Mc.y(area), width = area.getWidth(), height = area.getHeight();
        //#endif
        if (GameButtons.field(new Canvas(g), x, y, width, height, area.active, area.isFocused())) info.cancel();
    }
}

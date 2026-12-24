//#only MC >= 12005
package com.atw.modern.mixin;

import com.atw.modern.game.Turns;
import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#else
import net.minecraft.client.gui.GuiGraphics;
//#endif

/** Rows of the game's lists stand on whole interface units. While they move, they get the pixels between two of them. */
@Mixin(AbstractSelectionList.class)
public abstract class ListRowsMixin {
    //#if MC >= 260400
    @Inject(method = "extractListItems", at = @At("HEAD"))
    private void atw$shift(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractListItems", at = @At("HEAD"))
    private void atw$shift(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "renderListItems", at = @At("HEAD"))
    private void atw$shift(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        AbstractSelectionList<?> list = (AbstractSelectionList<?>) (Object) this;
        //#if MC >= 12104
        float rest = Turns.rest(list.scrollAmount());
        //#else
        float rest = Turns.rest(list.getScrollAmount());
        //#endif
        //#if MC >= 12106
        g.pose().pushMatrix();
        g.pose().translate(0, rest);
        //#else
        g.pose().pushPose();
        g.pose().translate(0, rest, 0);
        //#endif
    }

    //#if MC >= 260400
    @Inject(method = "extractListItems", at = @At("RETURN"))
    private void atw$back(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractListItems", at = @At("RETURN"))
    private void atw$back(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "renderListItems", at = @At("RETURN"))
    private void atw$back(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        //#if MC >= 12106
        g.pose().popMatrix();
        //#else
        g.pose().popPose();
        //#endif
    }
}

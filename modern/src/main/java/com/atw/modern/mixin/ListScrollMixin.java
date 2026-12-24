package com.atw.modern.mixin;

import com.atw.modern.game.Turns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#if MC >= 12104
import net.minecraft.client.gui.components.AbstractScrollArea;
//#else
import net.minecraft.client.gui.components.AbstractSelectionList;
//#endif

/** The game's own lists follow fingers on a trackpad. A notch of the wheel still moves them as the game has it. */
//#if MC >= 12104
@Mixin(AbstractScrollArea.class)
//#else
@Mixin(AbstractSelectionList.class)
//#endif
public abstract class ListScrollMixin {
    //#if MC >= 12002
    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void atw$follow(double x, double y, double across, double up, CallbackInfoReturnable<Boolean> info) {
    //#else
    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void atw$follow(double x, double y, double up, CallbackInfoReturnable<Boolean> info) {
    //#endif
        //#if MC >= 12104
        AbstractScrollArea list = (AbstractScrollArea) (Object) this;
        if (!list.isMouseOver(x, y)) return;
        double to = Turns.list(list, list.scrollAmount());
        //#else
        AbstractSelectionList<?> list = (AbstractSelectionList<?>) (Object) this;
        double to = Turns.list(list, list.getScrollAmount());
        //#endif
        if (Double.isNaN(to)) return;
        list.setScrollAmount(to);
        info.setReturnValue(true);
    }
}

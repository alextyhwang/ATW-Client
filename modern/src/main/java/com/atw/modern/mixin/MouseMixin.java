package com.atw.modern.mixin;

import com.atw.modern.Atw;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The map is dragged on top of Lunar's HUD editor, which must not see those presses. Our lists want the wheel as it came. */
@Mixin(MouseHandler.class)
public class MouseMixin {
    @Inject(method = "onScroll", at = @At("HEAD"))
    private void atw$turn(long window, double across, double up, CallbackInfo info) { com.atw.modern.game.Turns.arrive(up); }

    @Inject(method = "onScroll", at = @At("RETURN"))
    private void atw$turned(long window, double across, double up, CallbackInfo info) { com.atw.modern.game.Turns.gone(); }

    //#if MC >= 12109
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void atw$press(long window, net.minecraft.client.input.MouseButtonInfo info, int action, CallbackInfo done) {
        if (com.atw.modern.game.Keys.mouseFromGame(info.button()) == 0 && Atw.mouse(action != 0)) done.cancel();
    }
    //#else
    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void atw$press(long window, int button, int action, int held, CallbackInfo done) {
        if (button == 0 && Atw.mouse(action != 0)) done.cancel();
    }
    //#endif
}

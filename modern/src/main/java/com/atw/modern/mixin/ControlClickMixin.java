//#only MC < 260300
package com.atw.modern.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
//#if MC >= 12109
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#else
import org.spongepowered.asm.mixin.injection.ModifyVariable;
//#endif

/**
 * On a Mac Minecraft takes a left click for a right one while Control is held. Control also sprints, so whoever ran at somebody could not hit them.
 * It stays that way in menus. Since 26.3 Minecraft has a switch for it, which is off.
 */
@Mixin(MouseHandler.class)
public class ControlClickMixin {
    @Shadow private boolean mouseGrabbed;

    //#if MC >= 12109
    @Inject(method = "simulateRightClick", at = @At("HEAD"), cancellable = true)
    private void atw$left(MouseButtonInfo button, boolean down, CallbackInfoReturnable<MouseButtonInfo> info) {
        if (mouseGrabbed && down) info.setReturnValue(button);
    }
    //#else
    /** What is held with the button: 2 is Control. */
    @ModifyVariable(method = "onPress", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int atw$left(int held) { return mouseGrabbed ? held & ~2 : held; }
    //#endif
}

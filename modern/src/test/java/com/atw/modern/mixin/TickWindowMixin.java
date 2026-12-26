//#only MC >= 260200 || MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.test.TickLooks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: runTick is a whole frame. Its packets and ticks lie between these two of the game's own section names. */
@Mixin(Minecraft.class)
public abstract class TickWindowMixin {
    @Inject(method = "runTick", at = @At(value = "CONSTANT", args = "stringValue=scheduledPacketProcessing"))
    private void atw$open(boolean render, CallbackInfo info) { TickLooks.open(); }

    @Inject(method = "runTick", at = @At(value = "CONSTANT", args = "stringValue=Render"))
    private void atw$close(boolean render, CallbackInfo info) { TickLooks.close(); }
}

//#only MC >= 12103
package com.atw.modern.mixin;

import com.atw.modern.game.Early;
import net.minecraft.util.MemoryReserve;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Before 1.21.3 the game gives its reserve back without asking the collector. */
@Mixin(MemoryReserve.class)
public class ReserveMixin {
    @Redirect(method = "release", at = @At(value = "INVOKE", target = "Ljava/lang/System;gc()V"))
    private static void atw$notNow() {
        if (Early.clears()) System.gc();
    }
}

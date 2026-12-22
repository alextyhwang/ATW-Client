package com.atw.modern.mixin;

import net.minecraft.client.multiplayer.ServerStatusPinger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: Lunar adds servers to an empty list, and a test game must not ask any of them. */
@Mixin(ServerStatusPinger.class)
public class PingMixin {
    @Inject(method = "pingServer", at = @At("HEAD"), cancellable = true)
    private void atw$quiet(CallbackInfo info) {
        info.cancel();
    }
}

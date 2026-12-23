package com.atw.modern.mixin;

import com.atw.modern.Atw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//#if MC >= 11903
@Mixin(net.minecraft.client.multiplayer.ClientPacketListener.class)
public class ChatMixin {
    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void atw$command(String line, CallbackInfo info) {
        if (Atw.command(line)) info.cancel();
    }
}
//#elif MC >= 11900
@Mixin(net.minecraft.client.player.LocalPlayer.class)
public class ChatMixin {
    @Inject(method = "commandSigned", at = @At("HEAD"), cancellable = true)
    private void atw$command(String line, net.minecraft.network.chat.Component preview, CallbackInfo info) {
        if (Atw.command(line)) info.cancel();
    }
}
//#else
@Mixin(net.minecraft.client.player.LocalPlayer.class)
public class ChatMixin {
    @Inject(method = "chat", at = @At("HEAD"), cancellable = true)
    private void atw$command(String line, CallbackInfo info) {
        if (line.startsWith("/") && Atw.command(line)) info.cancel();
    }
}
//#endif

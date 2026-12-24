//#only MC >= 12100
package com.atw.modern.mixin;

import io.netty.channel.ChannelFuture;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Cancel closes the connection but does not wait for a network thread that is busy. Without this place Minecraft waits as before. */
@Mixin(Connection.class)
public class AbortMixin {
    @Redirect(method = "disconnect(Lnet/minecraft/network/DisconnectionDetails;)V", at = @At(value = "INVOKE", target = "Lio/netty/channel/ChannelFuture;awaitUninterruptibly()Lio/netty/channel/ChannelFuture;", remap = false), require = 0)
    private ChannelFuture atw$wait(ChannelFuture closing, DisconnectionDetails why) {
        if (why.reason() != ConnectScreen.ABORT_CONNECTION) return closing.awaitUninterruptibly();
        closing.awaitUninterruptibly(50);
        return closing;
    }
}

//#only MC >= 12001
package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.rebrand.connect.Attempt;
import com.atw.rebrand.connect.Pulse;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#else
import net.minecraft.client.gui.GuiGraphics;
//#endif

/** Esc leaves "Connecting to the server" as Cancel does, and an attempt without any sign of life ends by itself. */
@Mixin(ConnectScreen.class)
public abstract class ConnectMixin extends Screen {
    @Shadow
    private volatile Connection connection;
    @Shadow
    private ChannelFuture channelFuture;
    @Shadow
    private volatile boolean aborted;
    @Shadow
    @Final
    private Screen parent;
    @Shadow
    @Final
    private Component connectFailedTitle;

    @Unique
    private final Attempt atw$attempt = new Attempt();
    @Unique
    private Channel atw$channel;
    @Unique
    private boolean atw$listening;
    @Unique
    private int atw$unheard;

    protected ConnectMixin(Component title) {
        super(title);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void atw$watch(CallbackInfo info) {
        if (aborted) {
            info.cancel();
            return;
        }
        ChannelFuture future = channelFuture;
        if (atw$channel == null && future != null) {
            // The name is found.
            atw$channel = future.channel();
            atw$attempt.progress();
        }
        Connection up = connection;
        if (up != null) {
            if (!atw$listening && atw$channel != null) {
                atw$listening = true;
                atw$attempt.progress();
                atw$channel.pipeline().addFirst("atw_pulse", new Pulse(atw$attempt));
            }
            if (up.getPacketListener() == null) {
                // Whoever should hear of a connection that broke at once may not be set yet; then nobody would, and the screen would stay.
                if (!up.isConnected() && atw$unheard++ < 20) info.cancel();
            } else if (!(up.getPacketListener() instanceof ClientHandshakePacketListenerImpl)) atw$attempt.accepted();
        }
        if (atw$attempt.state() == Attempt.State.TIMED_OUT) {
            atw$stop();
            Mc.open(new DisconnectedScreen(parent, connectFailedTitle, Component.translatable("disconnect.timeout")));
            info.cancel();
        }
    }

    /** What Cancel does, without waiting for the network. */
    @Unique
    private void atw$stop() {
        atw$attempt.end();
        Channel channel;
        synchronized (this) {
            aborted = true;
            channel = channelFuture == null ? atw$channel : channelFuture.channel();
            if (channelFuture != null) channelFuture.cancel(true);
            channelFuture = null;
        }
        if (channel != null) channel.close();
    }

    @Inject(method = "shouldCloseOnEsc", at = @At("HEAD"), cancellable = true)
    private void atw$esc(CallbackInfoReturnable<Boolean> info) {
        info.setReturnValue(true);
    }

    @Override
    public void onClose() {
        atw$stop();
        Mc.open(parent);
    }

    //#if MC >= 260400
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void atw$line(GuiGraphicsExtractor g, CallbackInfo info) {
    //#elif MC >= 260100
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void atw$line(GuiGraphicsExtractor g, int mx, int my, float partial, CallbackInfo info) {
    //#else
    @Inject(method = "render", at = @At("TAIL"))
    private void atw$line(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
    //#endif
        if (atw$attempt.state() == Attempt.State.SLOW) new Canvas(g).centered("The server has not answered yet.", width / 2, height / 2 - 34, 0xFFA0A0A0, true);
    }
}

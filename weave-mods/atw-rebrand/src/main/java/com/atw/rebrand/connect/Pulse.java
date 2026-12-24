package com.atw.rebrand.connect;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

/** Sits before everything else on the connection and tells the attempt that the server sent something, even half a packet. */
public final class Pulse extends ChannelInboundHandlerAdapter {
    private final Attempt attempt;

    public Pulse(Attempt attempt) { this.attempt = attempt; }

    @Override public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
        attempt.progress();
        super.channelRead(context, message);
    }
}

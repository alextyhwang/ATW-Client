package com.atw.renderboost;

import java.lang.instrument.Instrumentation;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.command.CommandBus;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.PacketEvent;
import net.weavemc.api.event.RenderLivingEvent;
import net.weavemc.api.event.RenderWorldEvent;
import com.atw.renderboost.load.Arrival;
import net.minecraft.client.entity.EntityOtherPlayerMP;

public final class RenderBoostMod implements ModInitializer {
    @Override public void preInit(Instrumentation instrumentation) {
        // Do not load Minecraft classes during preInit.
        System.out.println("[ATW Render Boost] Minecraft 1.8.9; frame error/glyph switch and independent terrain VAO switch default OFF; no performance claim");
    }
    @Override public void init() {
        CommandBus.register(new BoostCommand());
        EventBus.subscribe(PacketEvent.Receive.class, event -> Arrival.packet(event.getPacket()));
        EventBus.subscribe(RenderWorldEvent.class, event -> Arrival.frame());
        if ("1".equals(System.getenv("ATW_LOBBY_TIMING"))) {
            EventBus.subscribe(RenderLivingEvent.Pre.class, event -> {
                if (event.getEntity() instanceof EntityOtherPlayerMP) RenderRuntime.playerDraw();
            });
        }
    }
}

package com.atw.feel;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.network.NetworkManager;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.RenderWorldEvent;
import net.weavemc.api.event.TickEvent;
import net.weavemc.api.event.WorldEvent;

/**
 * Makes a server feel as near as it can, without anything to set: what the client already knows is shown at once,
 * and a click counts for what was under the crosshair when it was made. The parts decide by themselves when they are of use.
 */
public final class Feel implements ModInitializer {
    /** For tests only: -Datw.feel.off=input,press,hits,count,throws,sparks,moves */
    private static final java.util.Set<String> OFF = new java.util.HashSet<>(Arrays.asList(System.getProperty("atw.feel.off", "").split(",")));
    private static NetworkManager connection;

    public static boolean on(String part) { return !OFF.contains(part); }

    @Override public void init() {
        EventBus.subscribe(TickEvent.Pre.class, event -> tick());
        EventBus.subscribe(TickEvent.Post.class, event -> { Press.ticked(); Moves.look(); });
        EventBus.subscribe(RenderWorldEvent.class, event -> { Moves.look(); Throws.draw(event.getPartialTicks()); });
        EventBus.subscribe(WorldEvent.Unload.class, event -> { Hits.leave(); Count.clear(); Throws.clear(); Press.clear(); });
    }

    private static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        NetworkManager now = mc.getNetHandler() == null ? null : mc.getNetHandler().getNetworkManager();
        if (now != connection) {
            // Trust and ping belong to one connection. Changing the lobby or the match behind it keeps them.
            connection = now;
            Ping.clear();
            Hits.forget();
        }
        if (mc.theWorld == null || mc.thePlayer == null) return;
        long time = System.nanoTime();
        Hits.tick(time);
        Count.tick(time);
        Throws.tick(time);
    }

    /** Nothing here is worth a crash: a part that fails is off until the next start. */
    static void failed(String part, Throwable error) {
        if (OFF.add(part)) System.out.println("[ATW Feel] " + part + " is off: " + error);
    }
}

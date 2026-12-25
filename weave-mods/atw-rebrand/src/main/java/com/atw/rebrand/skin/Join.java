package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.connect.Arrival;
import java.lang.reflect.Field;
import java.util.Collection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiDownloadTerrain;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.chunk.CompiledChunk;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Session;
import net.minecraft.world.World;

/**
 * Space on the launcher's loading screen: from the first main menu straight into Hypixel, once, as a click on it in the server list does. The
 * launcher's window stays over the game until {@link Arrival} says that there is something to see (src/launch/launchshow.h).
 */
final class Join {
    private static final String HYPIXEL = "mc.hypixel.net";
    private static Arrival arrival;

    private Join() {}

    /** When the main menu would be shown, in the middle of drawing it, or later while the launcher still covers it. False when the menu has to do. */
    static boolean begin() {
        if (!signedIn()) return false;
        Show.tell("joining", "");
        return true;
    }

    /** Every tick from then on. False once it is over. */
    static boolean goOn() {
        Minecraft mc = Minecraft.getMinecraft();
        Arrival.Answer answer;
        try {
            if (arrival == null) {
                arrival = new Arrival();
                mc.displayGuiScreen(new GuiConnecting(new GuiMultiplayer(mc.currentScreen), mc, server(mc)));
                return true;
            }
            boolean world = mc.currentScreen == null && mc.theWorld != null && mc.thePlayer != null;
            Arrival.Now now = world ? Arrival.Now.WORLD : mc.currentScreen instanceof GuiConnecting || mc.currentScreen instanceof GuiDownloadTerrain ? Arrival.Now.CONNECTING : Arrival.Now.OTHER;
            answer = arrival.tick(now, world ? mc.theWorld.getChunkProvider().getLoadedChunkCount() : 0, world && front(mc), world && drawn(mc));
        } catch (RuntimeException | LinkageError error) {
            ATWRebrand.log("Joining from the loading screen: " + error);
            answer = Arrival.Answer.SHOW;
        }
        if (answer == Arrival.Answer.WAITING) return true;
        Show.tell("drawn", answer == Arrival.Answer.THERE ? "world" : "other");
        return false;
    }

    /** The player's own entry, with what they once answered about its resource packs, or a new one. The list is only read, no server is asked. */
    private static ServerData server(Minecraft mc) {
        String test = test();
        if (test != null) return new ServerData("Test", test, false);
        try {
            ServerList list = new ServerList(mc);
            for (int i = 0; i < list.countServers(); i++) {
                ServerData one = list.getServerData(i);
                if (one.serverIP != null && one.serverIP.trim().matches("(?i)(mc\\.)?hypixel\\.net\\.?(:25565)?")) return one;
            }
        } catch (RuntimeException unreadable) {
            // Then without it.
        }
        return new ServerData("Hypixel", HYPIXEL, false);
    }

    /** Only for scripts/tests/connect, and only on this computer. */
    private static String test() {
        String address = System.getProperty("atw.join.test");
        return address != null && address.matches("127\\.0\\.0\\.1:\\d+") ? address : null;
    }

    /** The launcher started the game with the account, so its word counts. The game's own is for a start without it. */
    private static boolean signedIn() { return Show.told("online") || test() != null || token(); }

    private static boolean token() {
        Session session = Minecraft.getMinecraft().getSession();
        return session != null && session.getToken() != null && session.getToken().length() > 1;
    }

    /** For the log: who says that somebody is signed in. */
    static String account() { return "signed in: launcher " + (Show.told("online") ? "yes" : "no") + ", game " + (token() ? "yes" : "no"); }

    // ---- What can be seen ----

    /** The chunks before the player, as far as six of them. */
    private static boolean front(Minecraft mc) {
        Entity eyes = mc.getRenderViewEntity();
        if (eyes == null) return false;
        int far = Math.min(6, mc.gameSettings.renderDistanceChunks);
        for (int turn = -30; turn <= 30; turn += 30) {
            double angle = Math.toRadians(eyes.rotationYaw + turn);
            for (int step = 0; step <= far; step++)
                if (!sent(mc.theWorld, eyes.posX - Math.sin(angle) * step * 16, eyes.posZ + Math.cos(angle) * step * 16)) return false;
        }
        return true;
    }

    private static boolean sent(World world, double x, double z) {
        return !world.getChunkFromChunkCoords(MathHelper.floor_double(x) >> 4, MathHelper.floor_double(z) >> 4).isEmpty();
    }

    private static Field visible, renderChunk;
    private static boolean unknown;

    /**
     * Every part of the world the renderer has found in view was made at least once. Minecraft keeps that list to itself. If it is not where it was,
     * the moment without new chunks has to do.
     */
    private static boolean drawn(Minecraft mc) {
        if (unknown) return true;
        try {
            if (visible == null) {
                visible = RenderGlobal.class.getDeclaredField("renderInfos");
                visible.setAccessible(true);
            }
            Collection<?> parts = (Collection<?>) visible.get(mc.renderGlobal);
            Entity eyes = mc.getRenderViewEntity();
            if (parts.isEmpty() || eyes == null) return false;
            for (Object part : parts) {
                if (renderChunk == null) {
                    renderChunk = part.getClass().getDeclaredField("renderChunk");
                    renderChunk.setAccessible(true);
                }
                RenderChunk chunk = (RenderChunk) renderChunk.get(part);
                BlockPos at = chunk.getPosition();
                if (chunk.getCompiledChunk() == CompiledChunk.DUMMY && eyes.getDistanceSq(at) < 100 * 100 && sent(mc.theWorld, at.getX(), at.getZ())) return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException elsewhere) {
            ATWRebrand.log("Joining from the loading screen: the renderer keeps its list elsewhere (" + elsewhere + ")");
            return unknown = true;
        }
    }
}

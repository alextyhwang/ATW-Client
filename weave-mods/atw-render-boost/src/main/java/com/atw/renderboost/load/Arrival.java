package com.atw.renderboost.load;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.network.play.server.S26PacketMapChunkBulk;

/**
 * One line in the game's log for each change of world: how the ground came over the line, and when it was on the screen. So a slow line and a slow client
 * can be told apart afterwards. It names no server, player or place.
 */
public final class Arrival {
    private static final long QUIET = 3_000_000_000L, MOST = 60_000_000_000L, LONG = 1_000_000_000L;

    /** One change of world. The line's thread writes the upper part, the game's thread the lower one. */
    static final class Change {
        final long began;
        final Set<Long> places = new HashSet<>();
        long first, last, gap, position;
        int chunks, twice, early;
        long seen, whole, openSince;
        int slow, frames;
        Change(long began) { this.began = began; }

        synchronized void chunk(int x, int z, long now) {
            if (chunks == 0) first = now; else gap = Math.max(gap, now - last);
            last = now;
            chunks++;
            if (position == 0) early++;
            if (!places.add((long) x << 32 | z & 0xffffffffL)) twice++;
        }
        synchronized void position(long now) { if (position == 0) position = now; }

        /** After each frame: how many pieces of ground the last search met that are drawn, and that are not built yet. True when all is said. */
        synchronized boolean frame(int drawn, int waiting, long now) {
            frames++;
            if (chunks == 0) return now - began > MOST;
            if (drawn > 0 && seen == 0) seen = now;
            if (waiting == 0) { openSince = 0; if (whole < last || whole == 0) whole = now; }
            else {
                whole = 0;
                if (openSince == 0) openSince = now;
                if (now - openSince > LONG) slow = Math.max(slow, waiting);
            }
            return now - last > QUIET && whole != 0 || now - began > MOST;
        }

        synchronized String line(long now) {
            return String.format(Locale.ROOT, "Ground after a change of world: %d chunks in %.1f s, longest gap %.1f s, %d before the position, %d sent twice; first seen after %.1f s, all in view %s, %d pieces waited over 1 s, %d FPS; repaired: %d pieces looked at too early, %d chunks empty at first",
                    chunks, (last - first) / 1e9, gap / 1e9, position == 0 ? chunks : early, twice, seen == 0 ? -1 : (seen - began) / 1e9, whole == 0 ? "never" : String.format(Locale.ROOT, "after %.1f s", (whole - began) / 1e9),
                    slow, Math.round(frames / Math.max(1e-3, (now - began) / 1e9)), Loading.early, Loading.twice);
        }
    }

    private static volatile Change now, over;

    private Arrival() {}

    /** On the line's thread, before the game gets to it. */
    public static void packet(Packet<?> packet) {
        long time = System.nanoTime();
        if (packet instanceof S01PacketJoinGame || packet instanceof S07PacketRespawn) {
            // The next one may come before this one has had its line.
            if (now != null && now.chunks > 0) over = now;
            now = new Change(time);
            return;
        }
        Change change = now;
        if (change == null) return;
        if (packet instanceof S08PacketPlayerPosLook) change.position(time);
        else if (packet instanceof S21PacketChunkData) { if (((S21PacketChunkData) packet).getExtractedSize() > 0) change.chunk(((S21PacketChunkData) packet).getChunkX(), ((S21PacketChunkData) packet).getChunkZ(), time); }
        else if (packet instanceof S26PacketMapChunkBulk) {
            S26PacketMapChunkBulk many = (S26PacketMapChunkBulk) packet;
            for (int i = 0; i < many.getChunkCount(); i++) change.chunk(many.getChunkX(i), many.getChunkZ(i), time);
        }
    }

    /** The ground has stopped coming. */
    static boolean quiet() { Change change = now; return change == null || change.chunks > 0 && System.nanoTime() - change.last > LONG; }

    public static void frame() {
        int drawn = Loading.drawn, waiting = Loading.waiting;
        Change change = over;
        if (change != null) { over = null; say(change, System.nanoTime()); }
        change = now;
        if (change == null || Minecraft.getMinecraft().theWorld == null || !Loading.looked()) return;
        long time = System.nanoTime();
        if (!change.frame(drawn, waiting, time)) return;
        if (now == change) now = null;
        say(change, time);
    }

    private static void say(Change change, long time) {
        if (change.chunks > 0) System.out.println("[ATW Render Boost] " + change.line(time));
        Loading.early = Loading.twice = 0;
    }
}

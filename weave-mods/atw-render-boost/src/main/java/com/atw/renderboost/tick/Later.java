package com.atw.renderboost.tick;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;

/**
 * Work of a tick for which no frame waits: random blocks around the player (torches, portals), the light and tile entities of ten chunks, and the round over all chunks. A tick's own frame
 * has the most to do, so these come one by one in the frames from the fourth on. Each still happens once for each tick, on the game's thread, before the next tick does the same.
 */
public final class Later {
    /** Can change while the game runs. */
    public static boolean on = Boolean.parseBoolean(System.getProperty("atw.renderboost.tick.later", "true"));
    public static final int CHUNKS = 0, LIGHT = 1, RANDOM = 2;
    /** With fewer frames between two ticks there is no room: then all stays in the tick. */
    static final int ENOUGH = 12, FIRST = 4;

    private static final boolean[] waiting = new boolean[3];
    private static WorldClient world;
    private static int x, y, z, frames, last;
    private static boolean running;

    private Later() {}

    /** At the head of each of the three. True when it comes later. */
    public static boolean put(WorldClient of, int what) {
        if (running) return false;
        if (what == CHUNKS) {
            // The first of them in a tick.
            last = frames;
            frames = 0;
        }
        if (waiting[what]) run(what);
        if (!on || last < ENOUGH || of == null || of != Minecraft.getMinecraft().theWorld) return false;
        world = of;
        return waiting[what] = true;
    }

    public static boolean random(WorldClient of, int atX, int atY, int atZ) {
        // What still waits belongs to the old place.
        if (!put(of, RANDOM)) return false;
        x = atX;
        y = atY;
        z = atZ;
        return true;
    }

    public static boolean chunks() {
        Minecraft game = Minecraft.getMinecraft();
        // The server in this program has chunks of its own, on another thread.
        return game.isCallingFromMinecraftThread() && put(game.theWorld, CHUNKS);
    }

    /** At the beginning of a frame. */
    public static void frame() {
        if (++frames < FIRST) return;
        for (int what = 0; what < waiting.length; what++) if (waiting[what]) {
            run(what);
            return;
        }
    }

    private static void run(int what) {
        waiting[what] = false;
        WorldClient here = world;
        if (here == null || here != Minecraft.getMinecraft().theWorld) return;
        running = true;
        try {
            if (what == CHUNKS) here.getChunkProvider().unloadQueuedChunks();
            else if (what == LIGHT) here.updateBlocks();
            else here.doVoidFogParticles(x, y, z);
        } finally { running = false; }
    }
}

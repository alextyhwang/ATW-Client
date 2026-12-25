package com.atw.renderboost.tick;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/**
 * The chunks around all players, of which Minecraft visits ten in each tick, one after the other, for light and tile entities. It keeps them as two sets of objects and makes one of them
 * anew in each tick. Here a chunk is a bit in a square of 256 by 256, which wraps around.
 */
public final class ActiveChunks {
    /** Can change while the game runs. */
    public static boolean bits = Boolean.parseBoolean(System.getProperty("atw.renderboost.tick.active", "true"));
    static final int SIDE = 256, WORDS = SIDE / 64, EACH_TICK = 10, WIDEST = 64;

    /** What the hook adds to the client's world. */
    public interface Visited { void atw$visit(int x, int z); }

    private static final long[] active = new long[SIDE * WORDS], visited = new long[SIDE * WORDS];
    private static WeakReference<Object> world = new WeakReference<>(null);
    private static long[] centers = new long[64];
    private static int count, radius;
    private static boolean asked, collecting;

    private ActiveChunks() {}

    /** The client's world begins its tick. */
    public static void begin() { asked = bits; }

    /** Whether the places of the players that follow belong to it. */
    public static boolean take() {
        collecting = asked;
        asked = false;
        count = 0;
        return collecting;
    }

    /** A player's chunk. False when it is for the sets of the game after all. */
    public static boolean center(int x, int z, int distance) {
        if (count == 0) radius = distance;
        if (distance != radius || distance < 0 || distance > WIDEST) return collecting = false;
        long key = (long) x << 32 | z & 0xFFFFFFFFL;
        for (int i = 0; i < count; i++) if (centers[i] == key) return true;
        if (count == centers.length) centers = Arrays.copyOf(centers, 2 * count);
        centers[count++] = key;
        return true;
    }

    /** Visits the next ones. False when the game's own sets have them. */
    public static boolean visit(Visited of) {
        if (!collecting) return false;
        collecting = false;
        if (world.get() != of) {
            world = new WeakReference<>(of);
            Arrays.fill(visited, 0);
        }
        if (count == 0) return true;
        int middleX = (int) (centers[0] >> 32), middleZ = (int) centers[0];
        Arrays.fill(active, 0);
        for (int i = 0; i < count; i++) {
            int x = (int) (centers[i] >> 32), z = (int) centers[i];
            // Players that far away stand among chunks this client does not have.
            if (Math.abs((long) x - middleX) + radius > 127 || Math.abs((long) z - middleZ) + radius > 127) continue;
            for (int row = x - radius; row <= x + radius; row++) mark((row & SIDE - 1) * WORDS, z - radius & SIDE - 1, 2 * radius + 1);
        }
        boolean all = true;
        for (int i = 0; i < active.length; i++) all &= (visited[i] &= active[i]) == active[i];
        if (all) Arrays.fill(visited, 0);
        int left = EACH_TICK;
        for (int i = 0; i < active.length; i++) for (long open = active[i] & ~visited[i]; open != 0; open &= open - 1) {
            int bit = Long.numberOfTrailingZeros(open);
            visited[i] |= 1L << bit;
            of.atw$visit(near(i / WORDS, middleX), near(i % WORDS * 64 + bit, middleZ));
            if (--left == 0) return true;
        }
        return true;
    }

    /** The place with these last eight bits that is nearest to the middle. */
    private static int near(int bits, int middle) { return middle + (byte) (bits - middle); }

    private static void mark(int row, int from, int length) {
        while (length > 0) {
            int bit = from & 63, now = Math.min(length, 64 - bit);
            active[row + (from >> 6)] |= -1L >>> 64 - now << bit;
            from = from + now & SIDE - 1;
            length -= now;
        }
    }
}

package com.atw.renderboost.tick;

import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;

/** What the game looks up thousands of times in a tick, found at once: the data of an entity, the chunk at a place. The answers are the same objects the game's own maps hold (LookUpHook). */
public final class LookUps {
    /** Each can change while the game runs. */
    public static boolean data = on("data"), chunks = on("chunks"), walls = on("walls");
    private static final int NEAR = 32;
    /** Who loads and unloads chunks. Only this thread may use the short way, so it never sees a chunk that is gone. */
    private static Thread game;

    private LookUps() {}

    private static boolean on(String name) { return Boolean.parseBoolean(System.getProperty("atw.renderboost.tick." + name, "true")); }

    /** An entity's datum by its number, 0 to 31, or null when it was not asked before. Data are only ever added, and each keeps its object. */
    public static Object datum(Object[] known, int id) { return data && known != null && (id & ~31) == 0 ? known[id] : null; }

    public static Object[] know(Object datum, int id, Object[] known) {
        if (!data || datum == null || (id & ~31) != 0) return known;
        if (known == null) known = new Object[32];
        known[id] = datum;
        return known;
    }

    public static Chunk chunk(Chunk[] near, int x, int z) {
        if (near == null || !chunks || Thread.currentThread() != game) return null;
        Chunk there = near[(x & NEAR - 1) * NEAR + (z & NEAR - 1)];
        return there != null && there.xPosition == x && there.zPosition == z ? there : null;
    }

    public static Chunk[] keep(Chunk found, int x, int z, Chunk[] near) {
        if (found == null || !chunks || Thread.currentThread() != game || found.xPosition != x || found.zPosition != z || found instanceof EmptyChunk) return near;
        if (near == null) near = new Chunk[NEAR * NEAR];
        near[(x & NEAR - 1) * NEAR + (z & NEAR - 1)] = found;
        return near;
    }

    /** The chunk there was loaded or unloaded. */
    public static void changed(int x, int z, Chunk[] near) {
        game = Thread.currentThread();
        if (near != null) near[(x & NEAR - 1) * NEAR + (z & NEAR - 1)] = null;
    }
}

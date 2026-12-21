package com.atw.renderboost.particle;

import java.util.Arrays;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;

/** Direct-mapped light samples valid only inside one particle draw on one thread. */
public final class ParticleLight {
    private static final int BITS = 10, SIZE = 1 << BITS;
    private static final ThreadLocal<ParticleLight> LOCAL = new ThreadLocal<>();
    private static final boolean CHECK = "1".equals(System.getenv("ATW_LAB_DISPOSABLE"))
            && "1".equals(System.getenv("ATW_LAB_CHECK_LIGHT"));
    private final int[] stamps = new int[SIZE], values = new int[SIZE];
    private final long[] keys = new long[SIZE];
    private Object world;
    private int generation, depth, hits, mismatches;
    private boolean reported;

    public static void begin() {
        ParticleLight cache = LOCAL.get();
        if (cache == null) LOCAL.set(cache = new ParticleLight());
        cache.depth++;
        cache.reset(null);
    }

    public static void end() {
        ParticleLight cache = LOCAL.get();
        cache.depth--;
        cache.reset(null);
        if (CHECK && cache.hits >= 100000 && !cache.reported) {
            cache.reported = true;
            System.out.println("[ATW Render Boost] Light comparison hits=" + cache.hits
                    + " mismatches=" + cache.mismatches);
        }
    }

    private void reset(Object next) {
        world = next;
        if (++generation == 0) {
            Arrays.fill(stamps, 0);
            generation = 1;
        }
    }

    int lookup(Object source, long key) {
        if (world != source) reset(source);
        int slot = (int)((key * 0x9e3779b97f4a7c15L) >>> (64 - BITS));
        return stamps[slot] == generation && keys[slot] == key ? slot : ~slot;
    }

    void put(int slot, long key, int value) {
        keys[slot] = key;
        values[slot] = value;
        stamps[slot] = generation;
    }

    public static int read(World world, BlockPos pos, int minimum, Object entity) {
        ParticleLight cache = LOCAL.get();
        if (cache == null || cache.depth != 1 || minimum != 0 || !(entity instanceof EntityFX)
                || world.getClass() != WorldClient.class || pos.getY() < 0 || pos.getY() >= 256
                || Math.abs((long)pos.getX()) >= 30000000 || Math.abs((long)pos.getZ()) >= 30000000) {
            return world.getCombinedLight(pos, minimum);
        }
        long key = pos.toLong();
        int slot = cache.lookup(world, key);
        if (slot < 0) {
            int value = world.getCombinedLight(pos, minimum);
            cache.put(~slot, key, value);
            return value;
        }
        if (CHECK) {
            int actual = world.getCombinedLight(pos, minimum);
            cache.hits++;
            if (actual != cache.values[slot] && ++cache.mismatches == 1)
                System.out.println("[ATW Render Boost] Light comparison FAILED");
            return actual;
        }
        if (!cache.reported) {
            cache.reported = true;
            System.out.println("[ATW Render Boost] Particle light reuse active");
        }
        return cache.values[slot];
    }
}

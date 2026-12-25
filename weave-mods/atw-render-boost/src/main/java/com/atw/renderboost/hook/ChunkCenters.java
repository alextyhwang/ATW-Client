package com.atw.renderboost.hook;

import com.atw.renderboost.tick.ActiveChunks;

/** Per-invocation scratch space. Never shared across ticks, threads or worlds. */
public final class ChunkCenters {
    private final long[] keys = new long[64];
    private int count, radius;
    private int minX, maxX, minZ, maxZ;
    /** ActiveChunks keeps the places instead, and nothing goes into the set. */
    private boolean bits;

    public static ChunkCenters begin(boolean client) {
        if (!client) return null;
        ChunkCenters seen = new ChunkCenters();
        seen.bits = ActiveChunks.take();
        return seen;
    }

    public static boolean duplicate(ChunkCenters seen, int x, int z, int distance) {
        if (seen == null) return false;
        if (seen.bits && ActiveChunks.center(x, z, distance)) return true;
        seen.bits = false;
        if (seen.radius != distance) {
            seen.radius = distance;
            seen.count = 0;
        }
        long key = ((long)x << 32) | (z & 0xffffffffL);
        // The nearest previously completed square usually covers most of this
        // one. Keep just the largest intersection, in current-loop offsets.
        seen.minX = 1;
        seen.maxX = 0;
        int best = 0;
        for (int i = 0; i < seen.count; i++) {
            long old = seen.keys[i];
            if (old == key) return true;
            if (distance < 1 || distance > 64) continue;
            long dx = (old >> 32) - x;
            long dz = (long)(int)old - z;
            if (Math.abs(dx) > 2 * distance || Math.abs(dz) > 2 * distance) continue;
            int side = 2 * distance + 1;
            int area = (side - Math.abs((int)dx)) * (side - Math.abs((int)dz));
            if (area <= best) continue;
            best = area;
            seen.minX = Math.max(0, (int)dx) - distance;
            seen.maxX = Math.min(0, (int)dx) + distance;
            seen.minZ = Math.max(0, (int)dz) - distance;
            seen.maxZ = Math.min(0, (int)dz) + distance;
        }
        if (seen.count < seen.keys.length) seen.keys[seen.count++] = key;
        return false;
    }

    public static boolean covered(ChunkCenters seen, int xOffset, int zOffset) {
        return seen != null && xOffset >= seen.minX && xOffset <= seen.maxX
                && zOffset >= seen.minZ && zOffset <= seen.maxZ;
    }
}

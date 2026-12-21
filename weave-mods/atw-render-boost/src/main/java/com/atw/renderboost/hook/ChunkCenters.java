package com.atw.renderboost.hook;

/** Per-invocation scratch space. Never shared across ticks, threads or worlds. */
public final class ChunkCenters {
    private final long[] keys = new long[64];
    private int count, radius;

    public static ChunkCenters begin(boolean client) { return client ? new ChunkCenters() : null; }

    public static boolean duplicate(ChunkCenters seen, int x, int z, int distance) {
        if (seen == null) return false;
        if (seen.radius != distance) {
            seen.radius = distance;
            seen.count = 0;
        }
        long key = ((long)x << 32) | (z & 0xffffffffL);
        for (int i = 0; i < seen.count; i++) if (seen.keys[i] == key) return true;
        if (seen.count < seen.keys.length) seen.keys[seen.count++] = key;
        return false;
    }
}

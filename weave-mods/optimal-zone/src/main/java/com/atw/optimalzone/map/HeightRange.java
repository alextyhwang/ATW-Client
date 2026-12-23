package com.atw.optimalzone.map;

import java.util.Arrays;

/**
 * Heights as the map's pictures hold them. A level is the height of a surface above the world's floor plus one, from 2 to 511:
 * the upper eight bits go into alpha, the lowest into blue. Alpha zero means there is nothing. This also tracks which levels
 * are in use, without going through the map again.
 */
final class HeightRange {
    static final int HIGHEST = 511;
    private final int[] counts = new int[HIGHEST + 1];
    private int low = HIGHEST + 1, high;

    static int level(int y, int bottom) {
        return Math.max(2, Math.min(HIGHEST, y - bottom + 2));
    }

    static int pack(int level, int rgb) {
        return (level >> 1) << 24 | rgb & 0xfffffe | level & 1;
    }

    static int level(int pixel) {
        int upper = pixel >>> 24;
        return upper == 0 ? 0 : upper << 1 | pixel & 1;
    }

    /** Zero stands for nothing. */
    void replace(int before, int after) {
        if (before == after) return;
        if (before != 0) counts[before]--;
        if (after != 0) {
            counts[after]++;
            low = Math.min(low, after);
            high = Math.max(high, after);
        }
    }

    int min() {
        while (low <= high && counts[low] == 0) low++;
        return low > high ? 0 : low;
    }

    int max() {
        while (high >= low && counts[high] == 0) high--;
        return high < low ? 0 : high;
    }

    void clear() {
        Arrays.fill(counts, 0);
        low = HIGHEST + 1;
        high = 0;
    }
}

package com.atw.optimalzone.render;

import java.util.Arrays;

/** Track the packed texture's nonempty height range without rescanning the map. */
final class HeightRange {
    private final int[] counts = new int[256];
    private int low = 255, high;

    void replace(int previous, int next) {
        int before = previous >>> 24, after = next >>> 24;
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
        low = 255;
        high = 0;
    }
}

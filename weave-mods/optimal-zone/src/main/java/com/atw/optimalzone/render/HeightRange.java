package com.atw.optimalzone.render;

import java.util.Arrays;

/** Track the packed texture's nonempty height range without rescanning the map. */
final class HeightRange {
    private final int[] counts = new int[257];
    private int low = 256, high;

    // Alpha zero is reserved for empty cells. Only the two highest layers
    // share alpha, using one blue bit to distinguish their surface tops.
    static int pack(int y, int rgb) {
        if (y >= 254) return 0xff000000 | (rgb & 0xfffffe) | (y - 254);
        return ((y + 1) << 24) | (rgb & 0xffffff);
    }

    static int top(int pixel) {
        int a = pixel >>> 24;
        return a == 255 ? a + (pixel & 1) : a;
    }

    void replace(int previous, int next) {
        int before = top(previous), after = top(next);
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
        low = 256;
        high = 0;
    }
}

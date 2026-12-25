package com.atw.measure;

import java.util.Arrays;
import java.util.Locale;

/** Split whole frame intervals at the game's tick callback. Keep the unsplit low for qualification. */
public final class TickFrames {
    private static boolean pending;
    public static final int CAPACITY = 4_000_000;
    private static final boolean[] ticks = new boolean[CAPACITY];

    private TickFrames() {}

    public static void tick() { pending = true; }

    public static void frame(int index) {
        ticks[index] = pending;
        pending = false;
    }

    public static String report(long[] intervals) {
        return group(intervals, true, "tick") + group(intervals, false, "render");
    }

    private static String group(long[] intervals, boolean withTick, String prefix) {
        long[] group = new long[intervals.length];
        int n = 0;
        long sum = 0;
        for (int i = 0; i < intervals.length; i++) {
            if (ticks[i + 1] != withTick) continue;
            sum += intervals[i];
            group[n++] = intervals[i];
        }
        String count = " " + prefix + "Frames=" + n;
        if (n == 0) return count;
        Arrays.sort(group, 0, n);
        int worst = Math.max(1, n / 100);
        long slow = 0;
        for (int i = n - worst; i < n; i++) slow += group[i];
        return count + String.format(Locale.ROOT, " %sMs=%.3f %sLow=%.1f", prefix, sum / 1e6 / n, prefix, worst * 1e9 / slow);
    }
}

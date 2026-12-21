package com.atw.renderboost.benchmark;

import java.util.Arrays;

public final class FrameStatistics {
    public final int samples;
    public final int over360Hz, over240Hz, over237Hz, over120Hz, over60Hz;
    public final double medianMs, p95Ms, p99Ms, p999Ms, averageFps;
    public FrameStatistics(long[] nanos, int count) {
        if (count < 1 || count > nanos.length) throw new IllegalArgumentException("No valid samples");
        long[] sorted = Arrays.copyOf(nanos, count);
        double total = 0;
        int over360 = 0, over240 = 0, over237 = 0, over120 = 0, over60 = 0;
        for (long n : sorted) {
            if (n <= 0) throw new IllegalArgumentException("Frame interval must be positive");
            total += n;
            // Integer division floors each budget. Count strictly longer intervals.
            if (n > 1_000_000_000L / 360) over360++;
            if (n > 1_000_000_000L / 240) over240++;
            if (n > 1_000_000_000L / 237) over237++;
            if (n > 1_000_000_000L / 120) over120++;
            if (n > 1_000_000_000L / 60) over60++;
        }
        over360Hz = over360;
        over240Hz = over240;
        over237Hz = over237;
        over120Hz = over120;
        over60Hz = over60;
        Arrays.sort(sorted);
        samples = count;
        medianMs = percentile(sorted, 0.50) / 1e6;
        p95Ms = percentile(sorted, 0.95) / 1e6;
        p99Ms = percentile(sorted, 0.99) / 1e6;
        p999Ms = percentile(sorted, 0.999) / 1e6;
        averageFps = count * 1e9 / total;
    }
    // Nearest-rank percentiles; never average instantaneous FPS values.
    private static long percentile(long[] sorted, double q) {
        return sorted[Math.max(0, (int) Math.ceil(q * sorted.length) - 1)];
    }
}

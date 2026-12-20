package net.vulkanmod;

import java.util.Arrays;
import java.util.Locale;

/** Loaded only by AutoWorld. One bounded sample after chunk loading has settled. */
public final class FrameSample {
    private static final long[] intervals = new long[65536];
    private static long start, previous;
    private static int count;
    private static boolean finished;

    public static void record() {
        if (finished) return;
        long now = System.nanoTime();
        if (start == 0) start = now + 15_000_000_000L;
        if (now < start) return;
        if (previous != 0) intervals[count++] = now - previous;
        else start = now;
        previous = now;
        if (now - start < 30_000_000_000L && count < intervals.length) return;
        finished = true;
        Arrays.sort(intervals, 0, count);
        int late = 0;
        for (int i = 0; i < count; i++) if (intervals[i] > 1_000_000_000L / 240) late++;
        Initializer.LOGGER.info(String.format(Locale.ROOT,
            "[ATW] n=%d seconds=%.2f fps=%.1f p50=%.3f p95=%.3f p99=%.3f ms over240=%d",
            count, (now - start) / 1e9, count * 1e9 / (now - start),
            percentile(50), percentile(95), percentile(99), late));
    }

    private static double percentile(int p) {
        return intervals[(count * p - 1) / 100] / 1e6;
    }
}

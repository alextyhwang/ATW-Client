package com.atw.renderboost;

import com.atw.renderboost.benchmark.FrameStatistics;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Launch-only diagnostics. No player names, server addresses, positions or chat. */
final class LobbyTiming {
    private final long[] times = new long[65536];
    private final Executor executor;
    private final Consumer<String> log;
    private volatile boolean exporting;
    private Object world;
    private int width, height, distance, count, min, max;
    private long start, last, draws;

    LobbyTiming(Executor executor, Consumer<String> log) {
        this.executor = executor;
        this.log = log;
    }

    void playerDraw() {
        if (world != null) draws++;
    }

    void frame(long now, Object activeWorld, int players, int w, int h, int chunks) {
        if (activeWorld == null || world != activeWorld || width != w || height != h
                || distance != chunks || now <= last) {
            world = activeWorld;
            width = w;
            height = h;
            distance = chunks;
            start = last = now;
            min = max = players;
            count = 0;
            draws = 0;
            return;
        }
        min = Math.min(min, players);
        max = Math.max(max, players);
        times[count++] = now - last;
        last = now;
        if (now - start < 10_000_000_000L && count < times.length) return;
        // Don't block rendering on sorting or a slow log sink. Retain at most one report.
        if (!exporting) {
            long[] sample = Arrays.copyOf(times, count);
            int low = min, high = max;
            double drawsPerFrame = (double)draws / count;
            exporting = true;
            executor.execute(() -> {
                try {
                    report(sample, w, h, chunks, low, high, drawsPerFrame);
                } finally {
                    exporting = false;
                }
            });
        }
        min = max = players;
        count = 0;
        draws = 0;
        start = now;
    }

    private void report(long[] sample, int w, int h, int chunks, int low, int high, double drawsPerFrame) {
        FrameStatistics stats = new FrameStatistics(sample, sample.length);
        int over40 = 0;
        long worst = 0;
        for (long ns : sample) {
            if (ns > 25_000_000L) over40++;
            worst = Math.max(worst, ns);
        }
        log.accept(String.format(Locale.ROOT, "[ATW Lobby] %dx%d chunks=%d players=%d-%d frames=%d "
                        + "fps=%.1f p50=%.3f p95=%.3f p99=%.3f max=%.3f over240=%d over120=%d over60=%d over40=%d"
                        + " over237=%d p999=%.3f over360=%d drawsPerFrame=%.2f",
                w, h, chunks, low, high, sample.length, stats.averageFps, stats.medianMs,
                stats.p95Ms, stats.p99Ms, worst / 1e6, stats.over240Hz, stats.over120Hz, stats.over60Hz, over40,
                stats.over237Hz, stats.p999Ms, stats.over360Hz, drawsPerFrame));
    }
}

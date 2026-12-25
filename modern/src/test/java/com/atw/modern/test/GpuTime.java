//#only MC >= 260400
package com.atw.modern.test;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;

/**
 * The graphics chip's own time for each pass of a frame, by its timestamps: one before every pass, and what lies between two of
 * them belongs to the first. The chip works on some passes at once, so read neighbors together. Off unless a measurement runs.
 */
public final class GpuTime {
    private static final int FRAMES = 6, MARKS = 400;
    private static final GpuQueryPool[] pools = new GpuQueryPool[FRAMES];
    private static final String[][] names = new String[FRAMES][MARKS];
    private static final int[] used = new int[FRAMES];
    private static final Map<String, long[]> sums = new LinkedHashMap<>();
    private static final List<Long> frames = new ArrayList<>();
    private static int slot, counted, lost;
    private static boolean on, writing;
    private static String stage = "before";

    private GpuTime() {}

    static void begin() {
        for (int i = 0; i < FRAMES; i++) {
            if (pools[i] == null) pools[i] = RenderSystem.getDevice().createTimestampQueryPool(MARKS);
            used[i] = 0;
        }
        sums.clear();
        frames.clear();
        counted = lost = 0;
        on = true;
    }

    /** The part of the frame Iris is in. Passes are named after it. */
    public static void stage(String name) {
        stage = name;
    }

    /** Before each pass, outside of any other. */
    public static void pass(String name) {
        if (!on || writing || !RenderSystem.isOnRenderThread()) return;
        mark(stage + " / " + name);
    }

    private static void mark(String name) {
        int at = used[slot];
        if (at >= MARKS) {
            lost++;
            return;
        }
        // Writing one can itself reach the hook.
        writing = true;
        try {
            RenderSystem.getDevice().createCommandEncoder().writeTimestamp(pools[slot], at);
        } finally {
            writing = false;
        }
        names[slot][at] = name;
        used[slot] = at + 1;
    }

    /** A new frame: closes the last one and reads the oldest, which the chip has finished long ago. */
    static void frame() {
        if (!on) return;
        mark("end");
        slot = (slot + 1) % FRAMES;
        read(slot);
        used[slot] = 0;
        stage = "before";
        mark("before / start");
    }

    private static void read(int which) {
        int n = used[which];
        if (n < 2) return;
        OptionalLong[] at = pools[which].getValues(0, n);
        for (OptionalLong time : at) if (time.isEmpty()) {
            lost++;
            return;
        }
        double unit = RenderSystem.getDevice().getDeviceInfo().timestampPeriod();
        for (int i = 0; i + 1 < n; i++) {
            long[] sum = sums.computeIfAbsent(names[which][i], name -> new long[2]);
            sum[0] += (long) ((at[i + 1].getAsLong() - at[i].getAsLong()) * unit);
            sum[1]++;
        }
        frames.add((long) ((at[n - 1].getAsLong() - at[0].getAsLong()) * unit));
        counted++;
    }

    /** Milliseconds per frame, by stage and by pass; small ones only within their stage. */
    static void report(String of) {
        if (!on) return;
        on = false;
        if (counted == 0) {
            System.out.println("[ATWTEST] GPU " + of + " nothing measured, lost " + lost);
            return;
        }
        long[] all = frames.stream().mapToLong(Long::longValue).sorted().toArray();
        System.out.println(String.format(Locale.ROOT, "[ATWTEST] GPU %s mean=%.3f p50=%.3f p99=%.3f frames=%d lost=%d", of, Arrays.stream(all).average().orElse(0) / 1e6,
                all[all.length / 2] / 1e6, all[(int) (all.length * 0.99)] / 1e6, counted, lost));
        Map<String, Double> stages = new HashMap<>();
        sums.forEach((name, sum) -> stages.merge(name.split(" / ")[0], sum[0] / 1e6 / counted, Double::sum));
        stages.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .forEach(each -> System.out.println(String.format(Locale.ROOT, "[ATWTEST] GPU %s stage %.3f %s", of, each.getValue(), each.getKey())));
        sums.entrySet().stream().filter(each -> each.getValue()[0] / 1e6 / counted >= 0.02).sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0]))
                .forEach(each -> System.out.println(String.format(Locale.ROOT, "[ATWTEST] GPU %s pass %.3f x%.1f %s", of, each.getValue()[0] / 1e6 / counted, (double) each.getValue()[1] / counted, each.getKey())));
    }
}

package com.atw.modern.test;

import java.lang.reflect.Field;

/** Looks at a page's list a thousand times a second for some seconds and tells how it moved. */
public final class ScrollTrace {
    /** page field seconds */
    public static void start(String what) {
        String[] w = what.trim().split("[ ,]+");
        Thread t = new Thread(() -> { try { run(w); } catch (Throwable e) { say("ERROR " + e); } }, "trace");
        t.setDaemon(true);
        t.start();
    }

    private static void say(String s) { System.out.println("[ATWTEST] " + s); }

    private static void run(String[] w) throws Exception {
        Class<?> page = Class.forName("com.atw.rebrand.skin." + w[0], true, ScrollTrace.class.getClassLoader());
        Field list = page.getDeclaredField(w[1]); list.setAccessible(true);
        Object scroll = list.get(null);
        Field at; try { at = scroll.getClass().getDeclaredField("shown"); } catch (NoSuchFieldException old) { at = scroll.getClass().getDeclaredField("at"); }
        at.setAccessible(true);
        Field size = Class.forName("com.atw.rebrand.skin.Paint").getDeclaredField("s"); size.setAccessible(true);
        float s = size.getFloat(null), before = at.getFloat(scroll), first = before;
        long end = System.nanoTime() + (long) (Double.parseDouble(w[2]) * 1e9), last = 0, begin = 0;
        int steps = 0; double big = 0, worst = 0; java.util.List<Double> gaps = new java.util.ArrayList<>();
        StringBuilder some = new StringBuilder();
        while (System.nanoTime() < end) {
            Thread.sleep(0, 500_000);
            float now = at.getFloat(scroll);
            if (now == before) continue;
            long t = System.nanoTime();
            if (last != 0) gaps.add((t - last) / 1e6); else begin = t;
            last = t; steps++;
            double px = (now - before) * s; big = Math.max(big, Math.abs(px));
            if (steps <= 60) some.append(Math.round(px)).append(' ');
            before = now;
        }
        java.util.Collections.sort(gaps);
        say(String.format(java.util.Locale.ROOT, "trace %s: %d positions, %.0f real px in all, s=%.3f, biggest step %.0f px, %.0f ms long, gap median %.1f ms, 95%% %.1f ms | %s", w[0], steps, (before - first) * s, s, big, (last - begin) / 1e6,
                gaps.isEmpty() ? 0 : gaps.get(gaps.size() / 2), gaps.isEmpty() ? 0 : gaps.get(gaps.size() * 95 / 100), some));
    }
}

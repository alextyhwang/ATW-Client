package com.atw.renderboost;

import org.lwjgl.opengl.Display;

/**
 * The end of a frame without giving the processor away.
 *
 * Minecraft calls Thread.yield after it has shown each picture, and with an FPS limit LWJGL waits the last bit with it. Where every core has work, the system
 * then runs another program first, for 10 to 50 milliseconds, and the picture stands still. So the first is left out, and the last bit of a limited frame is
 * waited awake. The game sleeps as long as before, so its input is read at the same time as before.
 */
public final class Pace {
    /** Read in every frame. */
    public static boolean on = !"false".equals(System.getProperty("atw.frame.pace"));
    /** A sleep that took longer than this says nothing about the next one. */
    private static final long LONGEST = 4_000_000L;
    /** How long the last sleeps of a millisecond really took. */
    private static final long[] slept = new long[10];
    private static int turn;
    private static long next;

    static { java.util.Arrays.fill(slept, 1_000_000L); }

    private Pace() {}

    /** In place of Thread.yield after a picture. */
    public static void shown() { if (!on) Thread.yield(); }

    /** In place of Display.sync. */
    public static void sync(int fps) {
        if (!on || fps <= 0) { Display.sync(fps); return; }
        long now = System.nanoTime(), period = 1_000_000_000L / fps;
        // Waited for by the other way, or not at all for a while.
        if (next - now > period) next = now + period;
        until(next);
        next = Math.max(next + period, System.nanoTime());
    }

    /** Asleep as long as a sleep surely ends in time, and then awake. */
    static void until(long end) {
        long now = System.nanoTime();
        try {
            while (end - now > usual()) {
                Thread.sleep(1);
                long then = now;
                now = System.nanoTime();
                slept[turn++ % slept.length] = Math.min(now - then, LONGEST);
            }
        } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        while (end - System.nanoTime() > 0) { /* awake */ }
    }

    private static long usual() {
        long all = 0;
        for (long one : slept) all += one;
        return all / slept.length;
    }
}

package com.atw.optimalzone.crowd;

import java.util.Arrays;
import java.util.Locale;

/** Where a crowd's time goes, step by step. Only with -Datw.crowd.clock=true; otherwise Java leaves the calls out. {@link #report} says and forgets. */
public final class Clock {
    static final boolean ON = Boolean.getBoolean("atw.crowd.clock");
    static final int NAME_ASK = 0, NAME_PLACE = 1, NAME_DRAW = 2, OTHERS = 3, BODY_ASK = 4, CHANGED = 5, POSE = 6, MATRICES = 7, BOXES = 8, BODY_DRAW = 9, THINGS = 10, LAYERS = 11, OUTLINES = 12, HIDDEN = 13, TAKE = 14, SIGNS = 15, LOOKS = 16, LOOK = 17;
    private static final String[] NAMES = {"names asked", "names placed", "names drawn", "events of others", "bodies written down", "looked for changes", "poses", "matrices", "boxes", "bodies drawn", "things drawn", "layers of the game", "outlines drawn", "hidden?", "all of taking", "- by a sign", "- by a look", "looked at again"};
    private static final long[] since = new long[20], sum = new long[20], frame = new long[20], most = new long[20];
    private static final int[] times = new int[20], inFrame = new int[20], mostTimes = new int[20];
    private static int frames;

    private Clock() {}

    static void in(int step) { if (ON) since[step] = System.nanoTime(); }

    static void out(int step) {
        if (!ON) return;
        frame[step] += System.nanoTime() - since[step];
        inFrame[step]++;
    }

    static void count(int step) { if (ON) inFrame[step]++; }

    static void frame() {
        if (!ON) return;
        frames++;
        for (int i = 0; i < sum.length; i++) {
            sum[i] += frame[i]; times[i] += inFrame[i];
            most[i] = Math.max(most[i], frame[i]); mostTimes[i] = Math.max(mostTimes[i], inFrame[i]);
            frame[i] = 0; inFrame[i] = 0;
        }
    }

    /** Microseconds a frame, how often a frame, and the worst frame. The clock itself costs about 0.05 each time. */
    public static String report() {
        StringBuilder all = new StringBuilder("frames " + frames);
        for (int i = 0; i < NAMES.length; i++) all.append(String.format(Locale.ROOT, "\n%-20s %6.1f us  x%-6.1f worst %6.0f us x%d", NAMES[i], sum[i] / 1e3 / Math.max(1, frames), times[i] / (double) Math.max(1, frames), most[i] / 1e3, mostTimes[i]));
        for (long[] a : new long[][]{sum, frame, most}) Arrays.fill(a, 0);
        for (int[] a : new int[][]{times, inFrame, mostTimes}) Arrays.fill(a, 0);
        frames = 0;
        return all.toString();
    }
}

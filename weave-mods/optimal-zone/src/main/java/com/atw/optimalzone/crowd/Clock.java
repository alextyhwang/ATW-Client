package com.atw.optimalzone.crowd;

import java.util.Arrays;
import java.util.Locale;

/** Where a crowd's time goes, step by step. Only with -Datw.crowd.clock=true, or =log to have it in the log every ten seconds; otherwise Java leaves the calls out. {@link #report} says and forgets. */
public final class Clock {
    static final boolean ON = System.getProperty("atw.crowd.clock") != null, LOG = "log".equals(System.getProperty("atw.crowd.clock"));
    private static long told = System.nanoTime();
    static final int NAME_ASK = 0, NAME_PLACE = 1, NAME_DRAW = 2, OTHERS = 3, BODY_ASK = 4, CHANGED = 5, POSE = 6, MATRICES = 7, BOXES = 8, BODY_DRAW = 9, THINGS = 10, LAYERS = 11, OUTLINES = 12, HIDDEN = 13, TAKE = 14, SIGNS = 15, LOOKS = 16, LOOK = 17, OUTER = 18, SAME = 19;
    private static final String[] NAMES = {"names asked", "names placed", "names drawn", "events of others", "bodies written down", "looked for changes", "poses", "matrices", "boxes", "bodies drawn", "things drawn", "layers of the game", "outlines drawn", "hidden?", "all of taking", "- by a sign", "- by a look", "looked at again", "- outer layer", "signs of names"};
    private static final long[] since = new long[20], sum = new long[20], frame = new long[20], most = new long[20], ticks = new long[20];
    private static final int[] times = new int[20], inFrame = new int[20], mostTimes = new int[20];
    private static int frames, tickFrames;
    private static long time;
    static String said;

    private Clock() {}

    static void in(int step) { if (ON) since[step] = System.nanoTime(); }

    static void out(int step) {
        if (!ON) return;
        frame[step] += System.nanoTime() - since[step];
        inFrame[step]++;
    }

    static void count(int step) { if (ON) inFrame[step]++; }

    private static final java.util.TreeMap<String, Integer> WHY = new java.util.TreeMap<>();

    /** How often a frame something went the old way, by reason. */
    static void why(String reason) { if (ON) WHY.merge(reason, 1, Integer::sum); }

    static void frame() {
        if (!ON) return;
        frames++;
        net.minecraft.world.World world = net.minecraft.client.Minecraft.getMinecraft().theWorld;
        // The first picture after a tick is the one that pays for it.
        boolean tick = world != null && world.getTotalWorldTime() != time;
        if (tick) { time = world.getTotalWorldTime(); tickFrames++; }
        for (int i = 0; i < sum.length; i++) {
            if (tick) ticks[i] += frame[i];
            sum[i] += frame[i]; times[i] += inFrame[i];
            most[i] = Math.max(most[i], frame[i]); mostTimes[i] = Math.max(mostTimes[i], inFrame[i]);
            frame[i] = 0; inFrame[i] = 0;
        }
        if (LOG && System.nanoTime() - told > 10_000_000_000L) { told = System.nanoTime(); com.atw.optimalzone.OptimalZoneMod.log("[ATW Overlay] Crowd: " + report()); }
    }

    /** Microseconds a frame, how often a frame, and the worst frame. The clock itself costs about 0.05 each time. */
    public static String report() {
        StringBuilder all = new StringBuilder("frames " + frames + ", " + tickFrames + " after a tick");
        for (int i = 0; i < NAMES.length; i++) all.append(String.format(Locale.ROOT, "\n%-20s %6.1f us, after a tick %6.1f  x%-6.1f worst %6.0f us x%d", NAMES[i], sum[i] / 1e3 / Math.max(1, frames), ticks[i] / 1e3 / Math.max(1, tickFrames), times[i] / (double) Math.max(1, frames), most[i] / 1e3, mostTimes[i]));
        for (long[] a : new long[][]{sum, frame, most, ticks}) Arrays.fill(a, 0);
        for (int[] a : new int[][]{times, inFrame, mostTimes}) Arrays.fill(a, 0);
        for (java.util.Map.Entry<String, Integer> e : WHY.entrySet()) all.append(String.format(Locale.ROOT, "\nold way: %-60s x%.2f", e.getKey(), e.getValue() / (double) Math.max(1, frames)));
        WHY.clear();
        frames = tickFrames = 0;
        if (said != null) all.append("\n").append(said);
        return all.toString();
    }
}

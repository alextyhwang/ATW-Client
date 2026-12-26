package com.atw.measure;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.locks.LockSupport;
import org.lwjgl.opengl.*;

/**
 * How old the player's input is when the graphics card has finished the picture made from it, and how even the frames are. On together with "slow on".
 *
 * Two inputs: the look around, taken where Minecraft turns the camera, and clicks and keys, as old as the last time LWJGL was asked for them. The end is the
 * card's own clock at the end of the frame, brought onto Java's. What comes after it, showing the window and the screen, is not in it: nothing of ours changes
 * that, and a hidden window has none.
 *
 * A witness thread sleeps a millisecond at a time and notes when it slept much longer: then the computer or all of Java stood still, not the game's own work.
 */
public final class Latency {
    private static final int MOST = 200_000, QUERIES = 64;
    private static boolean running;
    private static long turned, turnedPolled, began, lag, lagAt;
    private static final long[][] KEPT = new long[MOST][];
    private static final int[] IDS = new int[QUERIES], OWNER = new int[QUERIES];
    private static int count, asked, answered;
    private static Thread witness;
    private static final List<long[]> GAPS = Collections.synchronizedList(new ArrayList<>());

    private Latency() {}

    private static java.lang.reflect.Field read, again;
    private static long agains;
    private static boolean looked;

    /** When the mouse and the keys were last asked for: after the last picture, or once more by ATW Feel, after the sleep of a limit. */
    private static long polled(long frame) {
        if (!looked) {
            looked = true;
            try {
                Class<?> input = Class.forName("com.atw.feel.Input");
                read = input.getDeclaredField("read");
                read.setAccessible(true);
                again = input.getField("again");
            } catch (ReflectiveOperationException | LinkageError none) { read = null; }
        }
        if (read == null) return frame;
        try {
            long now = again.getLong(null);
            boolean once = now != agains;
            agains = now;
            return once ? frame : read.getLong(null);
        } catch (IllegalAccessException closed) { return frame; }
    }

    private static long opened;

    /** The first work of a frame. */
    static void opens() { opened = System.nanoTime(); }

    /** The camera is about to be turned. */
    static void turns() { if (running) { turned = System.nanoTime(); turnedPolled = polled(opened); } }

    static void begin() {
        running = Slow.on;
        if (!running) return;
        if (IDS[0] == 0) for (int i = 0; i < QUERIES; i++) IDS[i] = GL15.glGenQueries();
        count = asked = answered = 0;
        turned = began = 0;
        lag = lag();
        lagAt = System.nanoTime();
        GAPS.clear();
        if (witness == null) {
            witness = new Thread(() -> {
                long last = System.nanoTime();
                while (true) {
                    LockSupport.parkNanos(1_000_000L);
                    long now = System.nanoTime();
                    if (running && now - last > 4_000_000L) GAPS.add(new long[]{last, now - last});
                    last = now;
                }
            }, "Measure witness");
            witness.setDaemon(true);
            witness.setPriority(Thread.MAX_PRIORITY);
            witness.start();
        }
    }

    /** Java's clock less the card's. Asked several times: the quickest answer is the best. */
    private static long lag() {
        long best = Long.MAX_VALUE, lag = 0;
        for (int i = 0; i < 12; i++) {
            long from = System.nanoTime(), card = GL32.glGetInteger64(GL33.GL_TIMESTAMP), to = System.nanoTime();
            if (to - from < best) { best = to - from; lag = from + (to - from) / 2 - card; }
        }
        return lag;
    }

    /** All of a frame is sent. */
    static void drawn() {
        if (!running) return;
        if (turned != 0 && count < MOST && asked - answered < QUERIES) {
            GL33.glQueryCounter(IDS[asked % QUERIES], GL33.GL_TIMESTAMP);
            OWNER[asked++ % QUERIES] = count;
            KEPT[count++] = new long[]{turned, turnedPolled, 0, Frames.side, System.nanoTime()};
        }
        turned = 0;
        take(false);
    }

    private static void take(boolean all) {
        while (answered < asked && (all || GL15.glGetQueryObjecti(IDS[answered % QUERIES], GL15.GL_QUERY_RESULT_AVAILABLE) != 0)) {
            KEPT[OWNER[answered % QUERIES]][2] = GL33.glGetQueryObjectui64(IDS[answered % QUERIES], GL15.GL_QUERY_RESULT);
            answered++;
        }
    }

    static void end(String name) {
        if (!running) return;
        running = false;
        take(true);
        // Both clocks drift a little against each other.
        long later = lag(), at = System.nanoTime();
        double drift = (later - lag) / (double) Math.max(1, at - lagAt);
        List<String> out = new ArrayList<>();
        out.add("# turned, input read, sent, card done (all on Java's clock), side");
        SortedMap<Long, List<long[]>> sides = new TreeMap<>();
        for (int i = 0; i < count; i++) {
            long[] one = KEPT[i];
            KEPT[i] = null;
            long done = one[2] + lag + (long) (drift * (one[4] - lagAt));
            out.add(one[0] + " " + one[1] + " " + one[4] + " " + done + " " + one[3]);
            sides.computeIfAbsent(one[3], none -> new ArrayList<>()).add(new long[]{done - one[0], done - one[1], done - one[4]});
        }
        for (Map.Entry<Long, List<long[]>> side : sides.entrySet()) {
            StringBuilder line = new StringBuilder("LATENCY " + name + " side=" + side.getKey() + " frames=" + side.getValue().size());
            String[] names = {"look", "click", "behind"};
            for (int kind = 0; kind < 3; kind++) {
                int of = kind;
                long[] all = side.getValue().stream().mapToLong(one -> one[of]).sorted().toArray();
                line.append(String.format(Locale.ROOT, " %s=%.2f/%.2f/%.2f", names[kind], all[all.length / 2] / 1e6, all[(int) (all.length * .99)] / 1e6, all[all.length - 1] / 1e6));
            }
            Measure.say(line.toString());
        }
        out.add("# the witness stood still: from, for");
        synchronized (GAPS) { for (long[] gap : GAPS) out.add("gap " + gap[0] + " " + gap[1]); }
        try { Files.write(Paths.get(Measure.plan() + "." + name + ".latency"), out, StandardCharsets.UTF_8); } catch (IOException full) { Measure.say("ERROR " + full); }
    }
}

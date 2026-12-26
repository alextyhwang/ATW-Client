package com.atw.measure;

import java.io.IOException;
import java.lang.management.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.lwjgl.opengl.*;

/**
 * What every frame of a measurement was made of, for the slow ones: "slow on" before "bench NAME". One line a frame in PLAN.NAME.parts: when it began, how long it
 * took, whether a tick was in it, ground sent (pieces, bytes), time in the garbage collector, classes loaded, the graphics card's own time, the wait at the end,
 * and then each of Minecraft's own sections with its time. scripts/benchmarks/slow_frames.py reads it.
 */
public final class Slow {
    private static final int KINDS = 9, QUERIES = 64;
    static boolean on;
    private static boolean running;
    private static final Map<String, Integer> NAMES = new HashMap<>();
    private static final List<String> ORDER = new ArrayList<>();
    private static long[] parts;
    private static long[][] frames;
    private static int used, count, section;
    private static long since, began, pieces, bytes, waited, waitFrom, collected, classes;
    private static Thread game;
    private static final ClassLoadingMXBean LOADING = ManagementFactory.getClassLoadingMXBean();
    private static final List<GarbageCollectorMXBean> COLLECTORS = ManagementFactory.getGarbageCollectorMXBeans();
    /** The card's clock at the start and the end of a frame, read some frames later. */
    private static final int[] ids = new int[QUERIES * 2], owner = new int[QUERIES];
    private static int asked, answered;

    private Slow() {}

    static void begin() {
        running = on;
        if (!on) return;
        game = Thread.currentThread();
        // Made once, so that the notes themselves leave no garbage.
        if (parts == null) { parts = new long[4_000_000]; frames = new long[60_000][]; for (int i = 0; i < frames.length; i++) frames[i] = new long[KINDS + 2]; }
        if (ids[0] == 0) for (int i = 0; i < ids.length; i++) ids[i] = GL15.glGenQueries();
        used = count = asked = answered = 0;
        began = 0;
        section = name("start");
        collected = collected();
        classes = LOADING.getTotalLoadedClassCount();
    }

    private static int name(String what) {
        Integer known = NAMES.get(what);
        if (known == null) { NAMES.put(what, known = ORDER.size()); ORDER.add(what); }
        return known;
    }

    private static long collected() { long all = 0; for (GarbageCollectorMXBean one : COLLECTORS) all += one.getCollectionTime(); return all; }

    static void section(String what) {
        if (!running || Thread.currentThread() != game) return;
        if (what.equals("mouse")) Latency.turns();
        if (what.equals("scheduledExecutables")) Latency.opens();
        long now = System.nanoTime();
        note(now);
        section = name(what);
    }

    private static void note(long now) {
        if (began != 0 && used < parts.length) parts[used++] = (long) section << 48 | Math.min(now - since, (1L << 48) - 1);
        since = now;
    }

    static void sent(int size) { if (running) { pieces++; bytes += size; } }

    static void wait(boolean begins) {
        if (!running) return;
        if (begins) {
            waitFrom = System.nanoTime();
            section("(the wait at the end)");
            if (began != 0 && asked - answered < QUERIES) { GL33.glQueryCounter(ids[asked % QUERIES * 2 + 1], GL33.GL_TIMESTAMP); owner[asked % QUERIES] = count; asked++; }
            while (answered < asked && GL15.glGetQueryObjecti(ids[answered % QUERIES * 2 + 1], GL15.GL_QUERY_RESULT_AVAILABLE) != 0) {
                int one = answered++ % QUERIES;
                if (owner[one] < frames.length) frames[owner[one]][7] = GL33.glGetQueryObjectui64(ids[one * 2 + 1], GL15.GL_QUERY_RESULT) - GL33.glGetQueryObjectui64(ids[one * 2], GL15.GL_QUERY_RESULT);
            }
        } else {
            waited += System.nanoTime() - waitFrom;
            section("(after it)");
            if (asked - answered < QUERIES) GL33.glQueryCounter(ids[asked % QUERIES * 2], GL33.GL_TIMESTAMP);
        }
    }

    /** One frame is over, the next begins. */
    static void frame(long now, boolean ticked) {
        if (!running) return;
        note(now);
        long gc = collected(), loaded = LOADING.getTotalLoadedClassCount();
        if (began != 0 && count < frames.length) {
            long[] one = frames[count];
            one[0] = began; one[1] = now - began; one[2] = ticked ? 1 : 0; one[3] = pieces; one[4] = bytes; one[5] = gc - collected; one[6] = loaded - classes; one[8] = waited; one[KINDS] = used;
            count++;
            if (count < frames.length) frames[count][7] = 0;
        }
        began = now;
        section = name("start");
        pieces = bytes = waited = 0;
        collected = gc;
        classes = loaded;
    }

    static void end(String what) {
        if (!running) return;
        running = false;
        List<String> out = new ArrayList<>();
        out.add("# " + String.join("|", ORDER));
        int from = 0;
        for (int i = 0; i < count; i++) {
            StringBuilder line = new StringBuilder(600);
            for (int kind = 0; kind < KINDS; kind++) line.append(frames[i][kind]).append(' ');
            for (int to = (int) frames[i][KINDS]; from < to; from++) line.append(parts[from] >>> 48).append(':').append(parts[from] & (1L << 48) - 1).append(' ');
            out.add(line.toString());
        }
        try { Files.write(Paths.get(Measure.plan() + "." + what + ".parts"), out, StandardCharsets.UTF_8); } catch (IOException full) { Measure.say("ERROR " + full); }
        Sampler.late();
    }
}

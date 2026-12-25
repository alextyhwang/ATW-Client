package com.atw.measure;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.lwjgl.opengl.*;

/**
 * Where a round goes. A second thread looks at the game's thread every few milliseconds and notes its whole stack, in Java and in native code alike (Java's own
 * recorder looks at one native thread at a time and so misses most of the driver). The graphics chip notes when it reaches Minecraft's own sections, in every 16th frame.
 */
public final class Sampler {
    private static volatile boolean on;
    private static Thread watcher, game;
    private static final Map<String, int[]> STACKS = new HashMap<String, int[]>();
    private static Map<Long, Long> before;
    private static long process, period;

    // One frame's stamps, read some frames later.
    private static final int MOST = 240;
    private static final int[] ids = new int[MOST];
    private static final long[] clock = new long[MOST];
    private static final String[] at = new String[MOST];
    private static int used, frame;
    private static boolean stamping, asked;
    private static final Map<String, long[]> CHIP = new LinkedHashMap<String, long[]>();
    private static int read;

    private Sampler() {}

    static void start(long every) {
        period = every * 1_000_000L;
        game = Thread.currentThread();
        STACKS.clear(); CHIP.clear(); read = 0;
        before = threads();
        process = processor();
        on = true;
        // 0: only the clocks, to see whether looking changes what is seen.
        if (every == 0) { watcher = null; return; }
        watcher = new Thread(Sampler::watch, "ATW lobby sampler");
        watcher.setDaemon(true);
        watcher.setPriority(Thread.MAX_PRIORITY);
        watcher.start();
    }

    private static final List<String> LATE = new ArrayList<String>();
    private static Path late;

    /** From now on: when a frame has taken longer than this, what the game's thread is at, every two milliseconds until it ends. Other frames are not touched. */
    static void late(long millis, Path file) {
        game = Thread.currentThread();
        late = file;
        try { Files.deleteIfExists(file); } catch (IOException held) { Measure.say("ERROR " + held); }
        Thread watch = new Thread(() -> {
            while (true) {
                java.util.concurrent.locks.LockSupport.parkNanos(2_000_000L);
                if (Frames.last == 0 || !Frames.busy() || System.nanoTime() - Frames.last < millis * 1_000_000L) continue;
                StackTraceElement[] stack = game.getStackTrace();
                StringBuilder line = new StringBuilder(4096).append(System.nanoTime()).append(' ');
                for (int i = stack.length - 1; i >= 0; i--) line.append(stack[i].getClassName()).append('.').append(stack[i].getMethodName()).append(stack[i].isNativeMethod() ? "*" : "").append(i == 0 ? "" : ";");
                synchronized (LATE) { LATE.add(line.toString()); }
            }
        }, "ATW lobby late frames");
        watch.setDaemon(true);
        watch.setPriority(Thread.MAX_PRIORITY);
        watch.start();
    }

    static void late() {
        if (late == null) return;
        synchronized (LATE) {
            try { Files.write(late, LATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (IOException full) { Measure.say("ERROR " + full); }
            LATE.clear();
        }
    }

    private static void watch() {
        long next = System.nanoTime();
        while (on) {
            StackTraceElement[] stack = game.getStackTrace();
            StringBuilder line = new StringBuilder(4096).append(Lobby.PARTS[Math.max(0, Lobby.part())]).append(Frames.ticked() ? "+" : "");
            for (int i = stack.length - 1; i >= 0; i--) line.append(';').append(stack[i].getClassName()).append('.').append(stack[i].getMethodName()).append(stack[i].isNativeMethod() ? "*" : "");
            STACKS.computeIfAbsent(System.nanoTime() / 333_000_000L + "@" + line, k -> new int[1])[0]++;
            next += period;
            long wait = next - System.nanoTime();
            if (wait > 0) java.util.concurrent.locks.LockSupport.parkNanos(wait); else next = System.nanoTime();
        }
    }

    static void stop(Path file, int frames, double seconds) {
        on = false;
        if (watcher != null) try { watcher.join(1000); } catch (InterruptedException e) { return; }
        List<String> out = new ArrayList<String>();
        out.add(String.format(Locale.ROOT, "# frames=%d seconds=%.3f processor=%.3f", frames, seconds, (processor() - process) / 1e9));
        for (Map.Entry<Long, Long> one : threads().entrySet()) {
            long used = one.getValue() - (before.containsKey(one.getKey()) ? before.get(one.getKey()) : 0);
            ThreadInfo info = ManagementFactory.getThreadMXBean().getThreadInfo(one.getKey());
            if (used > 20_000_000L && info != null) out.add(String.format(Locale.ROOT, "# thread %.3f %s", used / 1e9, info.getThreadName()));
        }
        for (Map.Entry<String, long[]> one : CHIP.entrySet()) out.add(String.format(Locale.ROOT, "# chip %.4f %.4f %s", one.getValue()[0] / 1e6 / Math.max(1, read), one.getValue()[1] / 1e6 / Math.max(1, read), one.getKey()));
        for (Map.Entry<String, int[]> one : STACKS.entrySet()) out.add(one.getKey() + " " + one.getValue()[0]);
        try { Files.write(file, out, StandardCharsets.UTF_8); } catch (IOException full) { Measure.say("ERROR " + full); }
    }

    private static Map<Long, Long> threads() {
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long[] all = bean.getAllThreadIds(), used = bean.getThreadCpuTime(all);
        Map<Long, Long> out = new HashMap<Long, Long>();
        for (int i = 0; i < all.length; i++) out.put(all[i], Math.max(0, used[i]));
        return out;
    }

    private static long processor() { return ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime(); }

    // ---- The graphics chip. Called by SectionHook on the game's thread ----

    // ---- Only ticks ----

    /** Which tick runs now, or 0. Minecraft's sections say when: tasks, which are the packets, then the ticks, then the drawing. */
    private static volatile int ticking;
    private static int ticks;
    private static volatile boolean onlyTicks;
    private static final List<String> LOOKS = new ArrayList<String>();

    /** Looks about four times a millisecond, but only while a tick or its packets run, and keeps every look: tick, nanoseconds, part of the lobby, stack from the outside in. */
    static void startTicks() {
        game = Thread.currentThread();
        ticks = 0;
        LOOKS.clear();
        onlyTicks = true;
        watcher = new Thread(() -> {
            long next = 0;
            while (onlyTicks) {
                int tick = ticking;
                if (tick == 0 || System.nanoTime() < next) { Thread.yield(); continue; }
                next = System.nanoTime() + 250_000L;
                StackTraceElement[] stack = game.getStackTrace();
                long now = System.nanoTime();
                // The look may have come too late.
                if (ticking != tick) continue;
                StringBuilder line = new StringBuilder(4096).append(tick).append(' ').append(now).append(' ').append(Lobby.PARTS[Math.max(0, Lobby.part())]).append(' ');
                for (int i = stack.length - 1; i >= 0; i--) line.append(stack[i].getClassName()).append('.').append(stack[i].getMethodName()).append(stack[i].isNativeMethod() ? "*" : "").append(i == 0 ? "" : ";");
                LOOKS.add(line.toString());
            }
        }, "ATW lobby tick sampler");
        watcher.setDaemon(true);
        watcher.setPriority(Thread.MAX_PRIORITY);
        watcher.start();
    }

    static void stopTicks(Path file) {
        if (!onlyTicks) return;
        onlyTicks = false;
        try { watcher.join(1000); Files.write(file, LOOKS, StandardCharsets.UTF_8); } catch (InterruptedException | IOException wrong) { Measure.say("ERROR ticks: " + wrong); }
        LOOKS.clear();
    }

    /** OptiFine draws the ground and everybody into the shadow map through the same sections as into the picture. */
    private static boolean shadow;
    private static final Map<String, String> SHADOW = new HashMap<String, String>();

    public static void section(String name) {
        if (Thread.currentThread() == game) {
            if (name.equals("shadow pass")) shadow = true;
            else if (name.equals("shadow postprocess")) shadow = false;
            else if (shadow && !name.startsWith("shadow")) name = SHADOW.computeIfAbsent(name, one -> "shadow: " + one);
        }
        Slow.section(name);
        if (onlyTicks && Thread.currentThread() == game) {
            if (name.equals("scheduledExecutables")) ticking = ++ticks;
            else if (name.equals("preRenderErrors")) ticking = 0;
        }
        StateCheck.section(name);
        Chip.section(name);
        if (!stamping || Thread.currentThread() != game || used >= MOST - 1) return;
        at[used] = name;
        clock[used] = System.nanoTime();
        GL33.glQueryCounter(ids[used++], GL33.GL_TIMESTAMP);
    }

    static void swap() {
        if (!on || !GLContext.getCapabilities().OpenGL33) return;
        if (ids[0] == 0) for (int i = 0; i < MOST; i++) ids[i] = GL15.glGenQueries();
        frame++;
        if (stamping) { stamping = false; asked = true; at[used] = "end"; clock[used] = System.nanoTime(); GL33.glQueryCounter(ids[used++], GL33.GL_TIMESTAMP); }
        else if (asked && GL15.glGetQueryObjecti(ids[used - 1], GL15.GL_QUERY_RESULT_AVAILABLE) != 0) {
            asked = false;
            long last = GL33.glGetQueryObjectui64(ids[0], GL15.GL_QUERY_RESULT);
            for (int i = 1; i < used; i++) {
                long now = GL33.glGetQueryObjectui64(ids[i], GL15.GL_QUERY_RESULT);
                long[] sum = CHIP.get(at[i - 1]);
                if (sum == null) CHIP.put(at[i - 1], sum = new long[2]);
                sum[0] += now - last;
                sum[1] += clock[i] - clock[i - 1];
                last = now;
            }
            read++;
        } else if (!asked && frame % 16 == 0) { used = 0; stamping = true; section("start"); }
    }
}

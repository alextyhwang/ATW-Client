package com.atw.measure;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

/** Times of whole frames and of their ends, and how many finished frames the graphics chip has not drawn yet. */
public final class Frames {
    enum Limit { NONE, FENCE, FINISH }

    static volatile Limit limit = Limit.NONE;
    static volatile boolean hidden;
    static java.nio.file.Path profile;
    /** Which of two variants draws now, and work nobody needs, in percent of each frame, to see whether a comparison notices it. */
    static int side;
    static double burn;
    private static long worked;
    /** When the last frame ended. */
    static volatile long last;
    /** Asked for once: what stands in the window itself, just before it is shown. */
    static Runnable window;
    private static final long[] AT = new long[400_000];
    /** The part of the lobby a frame belongs to, and 8 more when a tick came before it. */
    /** How long each frame waited in the swap. */
    private static final float[] SHOWN = new float[AT.length];
    private static float shownNow;
    private static final byte[] KIND = new byte[AT.length];
    private static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static volatile boolean ticked;
    /** Where in the round a frame ended, in microseconds. */
    private static final int[] PLACE = new int[AT.length];
    private static long made, cpu, paused, pauses, compiling;
    private static final int[] LATER = new int[3];
    private static int turn;
    private static int count, inactive, waiting, asked;
    private static long swapFrom, swapped, updateFrom, updated, swaps, end;
    private static String name;
    private static boolean queue;
    private static final ArrayDeque<Object> FENCES = new ArrayDeque<Object>();

    private Frames() {}

    static void begin(String what, double seconds, boolean fences) {
        name = what;
        queue = fences;
        count = inactive = waiting = asked = 0;
        swapped = updated = swaps = 0;
        made = THREADS.getThreadAllocatedBytes(Thread.currentThread().getId());
        cpu = THREADS.getCurrentThreadCpuTime();
        compiling = compiled();
        long[] gc = collector();
        pauses = gc[0];
        paused = gc[1];
        end = System.nanoTime() + (long) (seconds * 1e9);
        Slow.begin();
        Latency.begin();
    }

    static void tick() { ticked = true; }

    /** Whether this frame had a tick. */
    static boolean ticked() { return ticked; }

    private static long compiled() { return ManagementFactory.getCompilationMXBean().getTotalCompilationTime(); }

    /** Every frame for lobby.py: its place in the round in microseconds, how long it took in nanoseconds, whether a tick was in it, and the variant. */
    private static void write(long[] took) {
        StringBuilder all = new StringBuilder(took.length * 18).append("# ").append(Lobby.began()).append('\n');
        for (int i = 0; i < took.length; i++) all.append(PLACE[i + 1]).append(' ').append(took[i]).append(' ').append(KIND[i + 1] >> 3 & 1).append(' ').append(KIND[i + 1] >> 4 & 15).append('\n');
        try { java.nio.file.Files.write(java.nio.file.Paths.get(Measure.plan() + "." + name + ".frames"), all.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }
        catch (java.io.IOException full) { Measure.say("ERROR frames: " + full); }
    }

    private static long[] collector() {
        long[] all = new long[2];
        for (GarbageCollectorMXBean one : ManagementFactory.getGarbageCollectorMXBeans()) { all[0] += one.getCollectionCount(); all[1] += one.getCollectionTime(); }
        return all;
    }

    /** Frames a second of the slowest share, by their mean time. */
    private static double low(long[] sorted, int share) {
        int worst = Math.max(1, sorted.length / share);
        long slow = 0;
        for (int i = sorted.length - worst; i < sorted.length; i++) slow += sorted[i];
        return worst * 1e9 / slow;
    }

    /** Each part of the lobby, then frames with and without a tick: the mean time and the slowest hundredth. */
    private static void parts(long[] took, int frames) {
        StringBuilder line = new StringBuilder("PARTS " + name);
        for (int part = 0; part < Lobby.PARTS.length + 2; part++) {
            long[] own = new long[frames];
            int n = 0;
            long sum = 0;
            for (int i = 0; i < frames; i++) {
                int kind = KIND[i + 1];
                if (part < Lobby.PARTS.length ? (kind & 7) == part : (kind & 8) != 0 == (part == Lobby.PARTS.length)) { sum += took[i]; own[n++] = took[i]; }
            }
            if (n == 0) continue;
            own = Arrays.copyOf(own, n);
            Arrays.sort(own);
            line.append(String.format(Locale.ROOT, " %s=%.0f/%.0f/%.3fms", part < Lobby.PARTS.length ? Lobby.PARTS[part] : part == Lobby.PARTS.length ? "ticks" : "between", n * 1e9 / sum, low(own, 100), sum / 1e6 / n));
        }
        Measure.say(line.toString());
    }

    /** What the slowest hundredth is made of: waiting in the swap (of this frame or the one before), a tick, or work. And where frames of a display's turn pile up. */
    private static String slow(long[] took, int frames) {
        Integer[] by = new Integer[frames];
        for (int i = 0; i < frames; i++) by[i] = i;
        Arrays.sort(by, (a, b) -> Long.compare(took[b], took[a]));
        int most = Math.max(3, frames / 100), ticks = 0;
        double all = 0, swap = 0, mean = 0;
        for (int i = 0; i < frames; i++) mean += SHOWN[i + 1] / frames;
        StringBuilder each = new StringBuilder();
        for (int i = 0; i < most; i++) {
            int at = by[i];
            all += took[at] / 1e6 / most;
            swap += SHOWN[at + 1] / most;
            if ((KIND[at + 1] & 8) != 0) ticks++;
            if (i < 6) each.append(String.format(Locale.ROOT, " %.1f(%.1f%s)", took[at] / 1e6, SHOWN[at + 1], (KIND[at + 1] & 8) != 0 ? "t" : ""));
        }
        // The middle of frames with a tick and of those without.
        long[][] both = {new long[frames], new long[frames]};
        int[] of = new int[2];
        for (int i = 0; i < frames; i++) { int kind = (KIND[i + 1] & 8) != 0 ? 1 : 0; both[kind][of[kind]++] = took[i]; }
        for (int k = 0; k < 2; k++) { both[k] = Arrays.copyOf(both[k], of[k]); Arrays.sort(both[k]); }
        each.append(of[1] == 0 ? "" : String.format(Locale.ROOT, "; without a tick %.2f (p99 %.2f), with %.2f (p99 %.2f), %d", both[0][of[0] / 2] / 1e6, both[0][of[0] * 99 / 100] / 1e6, both[1][of[1] / 2] / 1e6, both[1][of[1] * 99 / 100] / 1e6, of[1]));
        int waits = 0;
        for (int i = 0; i < frames; i++) if (SHOWN[i + 1] > 4) waits++;
        return String.format(Locale.ROOT, "SLOW %s %d frames: %.2f ms, in the swap %.2f (all frames %.2f), with a tick %d; swaps over 4 ms %d of %d; slowest:%s", name, most, all, swap, mean, ticks, waits, frames, each);
    }

    static boolean busy() { return name != null; }

    static void frame() {
        if (burn > 0 && worked != 0) for (long now = System.nanoTime(), until = now + (long) ((now - worked) * burn / 100); System.nanoTime() < until; ) { }
        last = worked = System.nanoTime();
        if (name == null) return;
        long now = System.nanoTime();
        Slow.frame(now, ticked);
        if (count < AT.length) { PLACE[count] = (int) (Lobby.at() * 1e6); KIND[count] = (byte) (Math.max(0, Lobby.part()) | (ticked ? 8 : 0) | side << 4); SHOWN[count] = shownNow; AT[count++] = now; }
        ticked = false;
        if (!Display.isActive()) inactive++;
        if (now < end) return;
        int frames = count - 1;
        long[] took = new long[frames];
        for (int i = 0; i < frames; i++) took[i] = AT[i + 1] - AT[i];
        made = THREADS.getThreadAllocatedBytes(Thread.currentThread().getId()) - made;
        cpu = THREADS.getCurrentThreadCpuTime() - cpu;
        long[] gc = collector();
        double seconds = (AT[frames] - AT[0]) / 1e9;
        Slow.end(name);
        Latency.end(name);
        if (profile != null) { Sampler.stop(profile, frames, seconds); profile = null; }
        long compiler = compiled() - compiling;
        if (Lobby.round()) { parts(took, frames); write(took); Sampler.late(); Sampler.stopTicks(java.nio.file.Paths.get(Measure.plan() + "." + name + ".ticks")); Chip.stop(java.nio.file.Paths.get(Measure.plan() + "." + name + ".chip")); }
        String slow = slow(took, frames);
        Arrays.sort(took);
        Measure.say(String.format(Locale.ROOT, "BENCH %s fps=%.1f low1=%.1f low01=%.1f longest=%.2f p50=%.3f p99=%.3f swap=%.3f update=%.3f ahead=%s inactive=%d%% drawn=%s frames=%d made=%.1fKB cpu=%.3f gc=%dx%dms compiler=%dms", name, frames / seconds, low(took, 100), low(took, 1000), took[frames - 1] / 1e6,
                took[frames / 2] / 1e6, took[(int) (frames * 0.99)] / 1e6, swapped / 1e6 / Math.max(1, swaps), updated / 1e6 / Math.max(1, swaps), queue ? String.format(Locale.ROOT, "%.2f", waiting / (double) Math.max(1, asked)) : "-",
                100 * inactive / Math.max(1, count), Measure.seen(), frames, made / 1024.0 / frames, cpu / 1e6 / frames, gc[0] - pauses, gc[1] - paused, compiler));
        Measure.say(slow);
        name = null;
        while (!FENCES.isEmpty()) delete(FENCES.poll());
    }

    // ---- Called by SwapHook ----

    /** Says whether the frame is not to be shown. */
    public static boolean swap() {
        // This frame is drawn. Not all are swapped, so the camera for the next one is set here.
        net.minecraft.client.Minecraft game = net.minecraft.client.Minecraft.getMinecraft();
        if (game != null && game.thePlayer != null) Lobby.camera(game, game.thePlayer);
        if (window != null) { Runnable look = window; window = null; look.run(); }
        StateCheck.swap();
        Flip.swap();
        Factors.swap();
        Events.swap();
        Latency.drawn();
        Slow.wait(true);
        GroundBytes.swap(net.minecraft.client.Minecraft.getMinecraft());
        Sampler.swap();
        Chip.swap();
        Calls.swap();
        if (limit == Limit.FINISH) GL11.glFinish();
        if (limit == Limit.FENCE) while (!FENCES.isEmpty()) { Object last = FENCES.poll(); await(last); delete(last); }
        else if (queue && name != null) {
            while (!FENCES.isEmpty() && done(FENCES.peek())) delete(FENCES.poll());
            waiting += FENCES.size();
            asked++;
        }
        swapFrom = System.nanoTime();
        if (!hidden) return false;
        // Asking for the time stamp of two frames ago waits until it is there. A fence will not do: Zink leaves it lying and the wait lasts its whole second.
        if (LATER[0] == 0) for (int i = 0; i < LATER.length; i++) LATER[i] = GL15.glGenQueries();
        GL33.glQueryCounter(LATER[turn % 3], GL33.GL_TIMESTAMP);
        GL11.glFlush();
        if (++turn >= 3) GL33.glGetQueryObjectui64(LATER[turn % 3], GL15.GL_QUERY_RESULT);
        swapped += System.nanoTime() - swapFrom;
        swaps++;
        Slow.wait(false);
        // Nothing is swapped, so nobody calls swapDone.
        Flip.next();
        return true;
    }

    public static void swapDone() {
        Slow.wait(false);
        Flip.next();
        shownNow = (System.nanoTime() - swapFrom) / 1e6f;
        swapped += System.nanoTime() - swapFrom;
        swaps++;
        if (limit == Limit.FENCE || queue && name != null) FENCES.add(fence());
    }

    public static void update() { updateFrom = System.nanoTime(); }

    public static void updateDone() { updated += System.nanoTime() - updateFrom; }

    // ---- Two kinds of fences: Apple's OpenGL 2.1 has one of its own ----

    private static Object fence() {
        ContextCapabilities can = GLContext.getCapabilities();
        if (can.GL_ARB_sync) return ARBSync.glFenceSync(ARBSync.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (!can.GL_APPLE_fence) throw new IllegalStateException("no fences");
        IntBuffer one = BufferUtils.createIntBuffer(1);
        APPLEFence.glGenFencesAPPLE(one);
        APPLEFence.glSetFenceAPPLE(one.get(0));
        return one;
    }

    private static boolean done(Object fence) {
        if (fence instanceof GLSync) return ARBSync.glClientWaitSync((GLSync) fence, 0, 0) != ARBSync.GL_TIMEOUT_EXPIRED;
        return APPLEFence.glTestFenceAPPLE(((IntBuffer) fence).get(0));
    }

    private static void await(Object fence) {
        if (fence instanceof GLSync) ARBSync.glClientWaitSync((GLSync) fence, ARBSync.GL_SYNC_FLUSH_COMMANDS_BIT, 1_000_000_000L);
        else APPLEFence.glFinishFenceAPPLE(((IntBuffer) fence).get(0));
    }

    private static void delete(Object fence) {
        if (fence instanceof GLSync) ARBSync.glDeleteSync((GLSync) fence);
        else APPLEFence.glDeleteFencesAPPLE((IntBuffer) fence);
    }
}

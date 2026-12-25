package com.atw.measure;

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
    /** Asked for once: what stands in the window itself, just before it is shown. */
    static Runnable window;
    private static final long[] AT = new long[400_000];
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
        end = System.nanoTime() + (long) (seconds * 1e9);
    }

    static boolean busy() { return name != null; }

    static void frame() {
        if (name == null) return;
        long now = System.nanoTime();
        if (count < AT.length) AT[count++] = now;
        if (!Display.isActive()) inactive++;
        if (now < end) return;
        int frames = count - 1;
        long[] took = new long[frames];
        for (int i = 0; i < frames; i++) took[i] = AT[i + 1] - AT[i];
        Arrays.sort(took);
        long slow = 0;
        int worst = Math.max(1, frames / 100);
        for (int i = frames - worst; i < frames; i++) slow += took[i];
        double seconds = (AT[frames] - AT[0]) / 1e9;
        Measure.say(String.format(Locale.ROOT, "BENCH %s fps=%.1f low1=%.1f p50=%.3f p99=%.3f swap=%.3f update=%.3f ahead=%s inactive=%d%% drawn=%s frames=%d", name, frames / seconds, worst * 1e9 / slow,
                took[frames / 2] / 1e6, took[(int) (frames * 0.99)] / 1e6, swapped / 1e6 / Math.max(1, swaps), updated / 1e6 / Math.max(1, swaps), queue ? String.format(Locale.ROOT, "%.2f", waiting / (double) Math.max(1, asked)) : "-",
                100 * inactive / Math.max(1, count), Measure.seen(), frames));
        name = null;
        while (!FENCES.isEmpty()) delete(FENCES.poll());
    }

    // ---- Called by SwapHook ----

    public static void swap() {
        if (window != null) { Runnable look = window; window = null; look.run(); }
        if (limit == Limit.FINISH) GL11.glFinish();
        if (limit == Limit.FENCE) while (!FENCES.isEmpty()) { Object last = FENCES.poll(); await(last); delete(last); }
        else if (queue && name != null) {
            while (!FENCES.isEmpty() && done(FENCES.peek())) delete(FENCES.poll());
            waiting += FENCES.size();
            asked++;
        }
        swapFrom = System.nanoTime();
    }

    public static void swapDone() {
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

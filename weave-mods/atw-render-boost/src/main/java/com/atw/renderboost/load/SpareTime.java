package com.atw.renderboost.load;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collection;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.chunk.RenderChunk;

/**
 * New ground while the frames are limited, by the player or by VSync. Such a frame is mostly waiting, but OptiFine gives the builders a few pieces a frame and
 * sends what is finished once a frame, so at 60 FPS new ground took many times as long as without a limit. Here the game's thread goes on with it while it would
 * wait: it sends finished pieces, which gives the builders their memory back, and hands them the next.
 *
 * It stops in time for the next frame. How much a frame needs is known from those before it. Without a limit there is no spare time, and nothing changes.
 */
public final class SpareTime {
    /** Read in every frame. */
    public static boolean on = Loading.on("spare");
    /** What stays free before the next frame, whatever the measurements say. */
    private static final long SPARE = 1_000_000L, LONGEST = 100_000_000L;
    private static final int SEEN = 32;
    private static final Field QUEUE = Loading.queue("queueChunkUpdates"), SEND = Loading.queue("queueChunkUploads"), FREE = Loading.queue("queueFreeRenderBuilders"), OPEN = of("chunksToUpdate"), ALL = of("renderDispatcher");
    /** Of the last frames: how long drawing took after the ground was looked after, and with VSync how long the whole frame did. */
    private static final long[] rest = new long[SEEN], whole = new long[SEEN], work = new long[SEEN], sorted = new long[SEEN];
    private static int frame, builders, room;
    private static long began, after, until;
    private static boolean waiting;
    /** For tests: pieces sent and handed out in spare time. */
    public static long sent, handed;

    private SpareTime() {}

    private static Field of(String name) {
        try {
            Field field = RenderGlobal.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException other) { return null; }
    }

    // ---- The frame ----

    /** A frame begins. */
    public static void begins(long now) {
        if (began != 0) whole[frame % SEEN] = now - began;
        began = now;
        after = 0;
        frame++;
    }

    /** All is drawn, the window is shown next. With VSync that is where the waiting is, so ground comes before it. */
    public static void drawn() {
        long now = System.nanoTime();
        if (after != 0) rest[frame % SEEN] = now - after;
        work[frame % SEEN] = now - began;
        com.atw.renderboost.LateStart.drawn();
        if (Minecraft.getMinecraft().gameSettings.enableVsync) use();
    }

    /** The window is shown. With a limit the game would now sleep until the next frame. */
    public static void shown() {
        com.atw.renderboost.LateStart.shown();
        if (!Minecraft.getMinecraft().gameSettings.enableVsync) use();
    }

    /** How long a frame may take, or 0 when nothing limits it. */
    static long period() {
        Minecraft game = Minecraft.getMinecraft();
        if (!on || game.theWorld == null) return 0;
        if (!game.gameSettings.enableVsync) return game.isFramerateLimitBelowMax() ? 1_000_000_000L / Math.max(1, game.getLimitFramerate()) : 0;
        if (frame < SEEN) return 0;
        // The screen's own time is what a quarter of the frames stay below: those that missed a turn take twice as long.
        System.arraycopy(whole, 0, sorted, 0, SEEN);
        Arrays.sort(sorted);
        return sorted[SEEN / 4];
    }

    /** With VSync the graphics card has to be done too, and a frame that comes too late waits for a whole turn of the screen: more stays free. */
    private static long margin(long period) { return Minecraft.getMinecraft().gameSettings.enableVsync ? Math.max(SPARE, period / 4) : SPARE; }

    /** What drawing needs after the ground: nearly the most of the last frames. One that stood still for another reason does not count. */
    private static long needs() { return most(rest); }

    /**
     * How many pieces may be under way at once. The builders share the processor with the game's own ticks, so the less room the longest frames leave, the
     * fewer. When ticks get slower because of them, this gets smaller by itself.
     */
    private static int room(long period) { return Math.max(1, (int) ((float) Loading.BUILDERS * Math.max(0, period - most(work)) / period + 0.5F)); }

    private static long most(long[] of) {
        System.arraycopy(of, 0, sorted, 0, SEEN);
        Arrays.sort(sorted);
        return sorted[SEEN - 2];
    }

    // ---- Inside updateChunks ----

    /** Where updateChunks begins, before it sends finished pieces. Until when it may. */
    static long until(long theirs) {
        if (waiting) return until;
        long period = period();
        until = period == 0 ? 0 : began + period - needs() - margin(period);
        // If the frame already used the whole budget, let the normal dispatcher
        // catch up instead of throttling ground to one piece.
        if (until != 0 && until <= System.nanoTime()) until = 0;
        if (period != 0) room = room(period);
        return until == 0 ? theirs : Math.min(theirs, until);
    }

    /** Whether pieces are handed out by time and not by number. */
    static boolean limited() { return until != 0; }

    /** In place of the call that hands a piece to the builders. False: no more for now. */
    public static boolean later(ChunkRenderDispatcher all, RenderChunk piece) {
        if (until != 0 && !Loading.first()) {
            if (System.nanoTime() >= until && under(all) > 0 || under(all) >= room) return false;
            if (waiting) handed++;
        }
        return all.updateChunkLater(piece);
    }

    /** Pieces that wait for a builder, are being built or were not sent yet. Each keeps one of the builders' memories. */
    private static int under(ChunkRenderDispatcher all) {
        int free = Loading.size(FREE, all);
        builders = Math.max(builders, free);
        return builders - free + Loading.size(QUEUE, all);
    }

    /** updateChunks is done. */
    public static void done() { if (!waiting) after = System.nanoTime(); }

    // ---- The spare time ----

    private static void use() {
        long now = System.nanoTime(), period = period();
        if (period == 0 || period > LONGEST || QUEUE == null || SEND == null || FREE == null || OPEN == null || ALL == null) return;
        RenderGlobal world = Minecraft.getMinecraft().renderGlobal;
        ChunkRenderDispatcher all;
        try { all = (ChunkRenderDispatcher) ALL.get(world); } catch (IllegalAccessException other) { return; }
        long end = began + period - margin(period);
        if (all == null || Loading.first() || now >= end) return;
        waiting = true;
        until = end;
        try {
            while (now < end && busy(world, all)) {
                int finished = Loading.size(SEND, all);
                world.updateChunks(end);
                sent += finished;
                now = System.nanoTime();
                if (finished == 0) {
                    // Nothing to do until a builder is done. A short sleep may take a millisecond longer than asked.
                    if (end - now < 2 * SPARE) break;
                    LockSupport.parkNanos(200_000L);
                    now = System.nanoTime();
                }
            }
        } finally { waiting = false; }
    }

    /** Whether ground waits for a builder, is being built or is finished. */
    private static boolean busy(RenderGlobal world, ChunkRenderDispatcher all) {
        int free = Loading.size(FREE, all);
        builders = Math.max(builders, free);
        if (free < builders || Loading.size(SEND, all) > 0 || Loading.size(QUEUE, all) > 0) return true;
        try { return ((Collection<?>) OPEN.get(world)).size() > 0; }
        catch (IllegalAccessException other) { return false; }
    }
}

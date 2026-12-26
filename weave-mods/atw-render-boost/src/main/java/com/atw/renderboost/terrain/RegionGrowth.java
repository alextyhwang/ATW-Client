package com.atw.renderboost.terrain;

import com.atw.renderboost.MacOptions;
import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBCopyBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GLContext;

/**
 * Makes one of OptiFine's Render Regions larger, without damage to what is written next.
 *
 * OptiFine lets the graphics card copy the old buffer into the larger one, all of it, and writes the next pieces at once. Mesa's drivers put a piece that lies
 * wholly where nothing was yet straight into memory, without waiting for the card. So a piece could go in directly while the card still copied beside it: on an
 * Intel chip its first corners were lost, with Mesa on Vulkan whole pieces, until the ground was built again. Here only what is really used is copied, so that
 * no new piece lies half in it. With Mesa on Vulkan we also wait for that copy. A buffer starts its growing larger, so there are fewer of them.
 *
 * The same can happen wherever one piece goes through the card and its neighbor directly. So new pieces begin at a multiple of 64 bytes.
 */
public final class RegionGrowth {
    public static boolean on = !"false".equals(System.getProperty("atw.ground.growth"));
    /** Corners a buffer has at least once it grows. OptiFine begins with 4,096 and then grows by half, so most regions grew more than ten times. */
    static final int LEAST = 32768;
    /** For tests: how often, how long all of it took and the longest one, and each half of the repair on its own. */
    public static long grown, took, longest;
    static boolean exact = true, apart = true;
    /** Mesa on Vulkan does copies and later writes in an order of its own. */
    static boolean wait = "zink".equals(System.getenv("GALLIUM_DRIVER"));
    /** Sixteen corners of 28 bytes are seven times the 64 bytes that processors and graphics cards read and write at once. */
    static final int SEAM = 16;

    /** Where each growth waits for the card it is a late frame, so a buffer doubles there and grows half as often. Only when {@link RegionGaps} adds no further ones. */
    static boolean doubles = wait;

    private RegionGrowth() {}

    static int room(int now, int needed) {
        int room = Math.max(now, doubles ? LEAST : LEAST * 2 / 3 + 1);
        do room = (int) Math.min(Integer.MAX_VALUE, doubles ? room * 2L : room * 3L / 2); while (room < needed);
        return room;
    }

    /** Before a piece is written: a new one begins where no other shares its first 64 bytes. */
    public static void before(VboRegion region) { if (on && apart) region.positionTop = apart(region.positionTop); }

    static int apart(int place) { return place + SEAM - 1 & -SEAM; }

    /** In place of OptiFine's expandVbo. False: OptiFine does it. A Mac has a way of its own to copy, one after the other. */
    public static boolean grow(VboRegion region, int needed) {
        if (!on || MacOptions.mac()) return false;
        long began = System.nanoTime();
        int old = region.glBufferId, used = exact ? used(region) : region.capacity, room = used == 0 ? Math.max(LEAST, needed) : room(region.capacity, needed);
        int fresh = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, fresh);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) room * region.vertexBytes, GL15.GL_STATIC_DRAW);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        if (used > 0) {
            GL15.glBindBuffer(GL31.GL_COPY_READ_BUFFER, old);
            GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, fresh);
            long bytes = (long) used * region.vertexBytes;
            if (GLContext.getCapabilities().OpenGL31) GL31.glCopyBufferSubData(GL31.GL_COPY_READ_BUFFER, GL31.GL_COPY_WRITE_BUFFER, 0, 0, bytes);
            else ARBCopyBuffer.glCopyBufferSubData(GL31.GL_COPY_READ_BUFFER, GL31.GL_COPY_WRITE_BUFFER, 0, 0, bytes);
            GL15.glBindBuffer(GL31.GL_COPY_READ_BUFFER, 0);
            GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, 0);
            if (wait) GL11.glFinish();
        }
        GL15.glDeleteBuffers(old);
        region.glBufferId = fresh;
        region.capacity = room;
        // One number for each piece OptiFine draws, and no piece has fewer than four corners.
        region.bufferIndexVertex = BufferUtils.createIntBuffer(room / 4 + 1);
        region.bufferCountVertex = BufferUtils.createIntBuffer(room / 4 + 1);
        grown++;
        long time = System.nanoTime() - began;
        took += time;
        longest = Math.max(longest, time);
        return true;
    }

    /** Up to where pieces lie in the old buffer. The one it grows for is in the list already, with its new place behind the end. */
    static int used(VboRegion region) {
        int end = 0;
        if (!region.rangeList.isEmpty()) for (VboRange range = region.rangeList.getFirst().getItem(); range != null; range = range.getNext()) if (range.getPositionNext() <= region.capacity) end = Math.max(end, range.getPositionNext());
        return end;
    }

    /** One line for the lab. */
    public static String report() {
        String line = "grown=" + grown + " all=" + took / 1000 + "us longest=" + longest / 1000 + "us";
        grown = took = longest = 0;
        return line;
    }
}

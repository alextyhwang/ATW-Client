package com.atw.renderboost.terrain;

import com.atw.renderboost.MacOptions;
import java.nio.ByteBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBCopyBuffer;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GLContext;

/**
 * OptiFine's Render Regions on drivers without ARB_copy_buffer, which is Apple's OpenGL 2.1. OptiFine needs that extension only to move ground around inside
 * its large buffers. Here the few bytes that move are read back and written again. Drawing itself is OpenGL 1.4.
 *
 * Where there are no regions, OptiFine does worse than leave them out: while the option is on, it takes the vertex buffers away too, and draws the whole ground
 * from display lists. On a Mac that is slow, so there the option counts as off as long as it cannot work, and "Use VBOs" as what it says.
 */
public final class RegionCopies {
    private static final int READ = 0x8F36, WRITE = 0x8F37;
    private static final boolean MAC = MacOptions.mac(), WANTED = wanted(System.getProperty("atw.renderboost.regionCopies"), MacOptions.on("regions"));
    /** The measurement switches this off to draw as OptiFine would. */
    public static volatile boolean honest = MAC;
    private static boolean told;
    /** A field {@link com.atw.renderboost.hook.RegionCopyHook} leaves in OptiFine's class once its copies come here. */
    public static final String MARK = "atw$copies";
    private static boolean replacing;
    private static int from, to;
    private static ByteBuffer moved;
    /** For tests: how often and how much. */
    public static long times, bytes;

    private RegionCopies() {}

    static boolean wanted(String asked, boolean mac) { return asked == null ? mac : "true".equals(asked); }

    public static boolean wanted() { return WANTED; }

    /** Whether the hook on OptiFine's own question is needed: on a Mac, and for the tests of it. */
    public static boolean asks() { return MAC || WANTED; }

    /** OptiFine's option, where OptiFine asks for it. */
    public static boolean regions(boolean option, boolean possible) {
        if (!option || possible || !honest) return option;
        if (!told) {
            told = true;
            System.out.println("[ATW Render Boost] No Render Regions with this driver: the ground comes from vertex buffers, not from display lists");
        }
        return false;
    }

    /** What OptiFine is told about ARB_copy_buffer. */
    public static boolean supported(boolean extension) {
        replacing = !extension && WANTED && GLContext.getCapabilities().OpenGL15 && ready();
        if (replacing) System.out.println("[ATW Render Boost] Render Regions without ARB_copy_buffer");
        return extension || replacing;
    }

    private static boolean ready() {
        try {
            Class.forName("net.optifine.render.VboRegion", false, RegionCopies.class.getClassLoader()).getDeclaredField(MARK);
            return true;
        } catch (ReflectiveOperationException | LinkageError other) { return false; }
    }

    /** In place of glBindBuffer in OptiFine's regions, for the two places the extension adds and for all others. */
    public static void bind(int target, int buffer) {
        if (!replacing || target != READ && target != WRITE) GL15.glBindBuffer(target, buffer);
        else if (target == READ) from = buffer;
        else to = buffer;
    }

    public static void copy(int read, int write, long at, long put, long size) {
        if (!replacing) {
            if (GLContext.getCapabilities().OpenGL31) GL31.glCopyBufferSubData(read, write, at, put, size);
            else ARBCopyBuffer.glCopyBufferSubData(read, write, at, put, size);
            return;
        }
        if (size <= 0) return;
        if (moved == null || moved.capacity() < size) moved = BufferUtils.createByteBuffer((int) Math.max(size, 1 << 18));
        moved.clear();
        moved.limit((int) size);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, from);
        GL15.glGetBufferSubData(GL15.GL_ARRAY_BUFFER, at, moved);
        if (to != from) GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, to);
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, put, moved);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        times++;
        bytes += size;
        // A region that grew leaves several megabytes behind. Moves of one piece are far smaller.
        if (moved.capacity() > 1 << 22) moved = null;
    }
}

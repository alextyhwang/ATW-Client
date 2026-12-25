package com.atw.renderboost.terrain;

import com.atw.renderboost.MacOptions;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

/**
 * Where a piece of ground goes inside one of OptiFine's Render Regions: into a gap that others left, or to the end.
 *
 * OptiFine always takes the end and closes the gaps by moving one piece after each draw, inside the same buffer: each lands where the one before it just came
 * from, and where the graphics card may still be reading for a draw. With Mesa on Vulkan that order is not kept, and a piece ends up with corners of another:
 * holes in the ground and long streaks, until it is built again. Here no piece moves. A gap waits a moment before it is used, until nothing reads it any more.
 */
public final class RegionGaps {
    /** Not final, so that a test can compare within one game. */
    public static boolean on = !"false".equals(System.getProperty("atw.ground.gaps"));
    private static volatile boolean placed;
    /** Nanoseconds a gap rests: longer than the graphics card is ever behind. */
    static final long REST = 200_000_000L;
    private static final String ORDER = System.getProperty("atw.ground.order", "flush");
    /** For tests: what is written where, as it leaves for the graphics card. */
    public static BiConsumer<VboRange, ByteBuffer> watcher;
    public static long inGaps, atEnd, grown, longest;

    /** Free places from front to back, none inside another. */
    private final List<long[]> gaps = new ArrayList<>();

    private RegionGaps() {}

    /** The hook found its places in OptiFine's class. */
    public static void placed() { placed = true; }

    /** Whether no piece moves in a region: then regions are safe with a shader pack too. */
    public static boolean still() {
        // OptiFine's class may not be there yet.
        try { Class.forName("net.optifine.render.VboRegion"); } catch (ClassNotFoundException | LinkageError none) { return false; }
        return on && placed;
    }

    /** In place of OptiFine's bufferData. False: OptiFine does it. */
    public static boolean write(VboRegion region, Object known, ByteBuffer data, VboRange range) {
        if (!(known instanceof RegionGaps)) return false;
        ((RegionGaps) known).write(region, data, range, System.nanoTime());
        return true;
    }

    /** What a region keeps in its field: null as long as OptiFine manages it. */
    public static Object of(VboRegion region, Object known) {
        boolean ours = on && !MacOptions.mac();
        if (ours == (known != null)) return known;
        List<VboRange> pieces = new ArrayList<>();
        if (!region.rangeList.isEmpty()) for (VboRange range = (VboRange) region.rangeList.getFirst().getItem(); range != null; range = range.getNext()) pieces.add(range);
        pieces.sort(Comparator.comparingInt(VboRange::getPosition));
        if (ours) {
            RegionGaps fresh = new RegionGaps();
            int end = 0;
            for (VboRange range : pieces) { fresh.free(end, range.getPosition() - end, System.nanoTime()); end = range.getPositionNext(); }
            fresh.free(end, region.positionTop - end, System.nanoTime());
            return fresh;
        }
        // OptiFine's list goes from front to back.
        for (VboRange range : pieces) { region.rangeList.remove(range.getNode()); region.rangeList.addLast(range.getNode()); }
        region.compactRangeLast = null;
        return null;
    }

    private void write(VboRegion region, ByteBuffer data, VboRange range, long now) {
        int from = range.getPosition(), had = range.getSize(), size = data.limit() / region.vertexBytes;
        if (size > had || size <= 0) {
            if (from >= 0) region.rangeList.remove(range.getNode());
            int to = size <= 0 ? -1 : take(size, now);
            if (to >= 0) inGaps++;
            else if (size > 0) {
                atEnd++;
                RegionGrowth.before(region);
                to = region.positionTop;
                region.positionTop += size;
                if (region.positionTop > region.capacity) {
                    grown++;
                    // OptiFine copies all into a larger buffer. With Mesa on Vulkan that copy can run before the pieces that were written just now, and they are lost.
                    if (ORDER.equals("finish")) GL11.glFinish();
                    else if (ORDER.equals("flush")) GL11.glFlush();
                    region.checkVboSize(region.positionTop);
                }
            }
            if (from >= 0) free(from, had, now);
            range.setPosition(to);
            if (size > 0) region.rangeList.addLast(range.getNode());
        } else free(from + size, had - size, now);
        size = Math.max(size, 0);
        range.setSize(size);
        region.sizeUsed += size - had;
        // Also when nothing is left: many sides of a piece go when its neighbor appears.
        if (watcher != null) watcher.accept(range, data);
        if (size == 0) return;
        region.bindBuffer();
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) range.getPosition() * region.vertexBytes, data);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        longest = Math.max(longest, System.nanoTime() - now);
    }

    void free(int from, int size, long now) {
        if (size <= 0) return;
        int at = gaps.size();
        while (at > 0 && gaps.get(at - 1)[0] > from) at--;
        gaps.add(at, new long[]{from, size, now});
    }

    /** The smallest rested gap that is large enough, or -1. Rested neighbors become one on the way. */
    int take(int size, long now) {
        int best = -1;
        for (int i = 0; i < gaps.size(); i++) {
            long[] gap = gaps.get(i);
            if (now - gap[2] < REST) continue;
            while (i + 1 < gaps.size() && gaps.get(i + 1)[0] == gap[0] + gap[1] && now - gaps.get(i + 1)[2] >= REST) gap[1] += gaps.remove(i + 1)[1];
            if (gap[1] >= size && (best < 0 || gap[1] < gaps.get(best)[1])) best = i;
        }
        if (best < 0) return -1;
        long[] gap = gaps.get(best);
        int to = (int) gap[0];
        gap[0] += size;
        gap[1] -= size;
        if (gap[1] == 0) gaps.remove(best);
        return to;
    }

    static RegionGaps empty() { return new RegionGaps(); }
}

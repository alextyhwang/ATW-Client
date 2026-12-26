package com.atw.renderboost.terrain;

import com.atw.renderboost.MacOptions;
import com.atw.renderboost.ground.Ground;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;
import org.lwjgl.opengl.GL15;

/**
 * Where a piece of ground goes inside one of OptiFine's Render Regions: into a gap that others left, or to the end.
 *
 * OptiFine always takes the end and closes the gaps by moving one piece after each draw, inside the same buffer: each lands where the one before it just came
 * from, and where the graphics card may still be reading for a draw. With Mesa on Vulkan that order is not kept, and a piece ends up with corners of another:
 * holes in the ground and long streaks, until it is built again. Here no piece moves. A gap waits a moment before it is used, until nothing reads it any more.
 *
 * With Mesa on Vulkan a full region gets a further one beside it, and nothing is copied. A larger buffer in its place ({@link RegionGrowth}) would have to wait
 * until the graphics card is done with everything. The price is one draw more for each in every frame. So an area begins with a buffer as large as areas needed
 * lately. Where nothing has to wait, a region grows in place.
 */
public final class RegionGaps {
    /** Not final, so that a test can compare within one game. */
    public static boolean on = !"false".equals(System.getProperty("atw.ground.gaps"));
    private static volatile boolean placed;
    /** Nanoseconds a gap rests: longer than the graphics card is ever behind. */
    static final long REST = 200_000_000L;
    /** For tests: what is written where, as it leaves for the graphics card. */
    public static BiConsumer<VboRange, ByteBuffer> watcher;
    public static long inGaps, atEnd, grown, longest;

    /** Further regions made for a full region, and the ones whose GL storage was released. */
    public static long furtherGenerated, furtherDeleted;

    /** Not final, so that a test can compare within one game: further regions, or a larger one. */
    public static boolean further = Boolean.parseBoolean(System.getProperty("atw.ground.further", String.valueOf(RegionGrowth.wait)));
    private static volatile boolean pieces, chains;
    /** Whose corners are being sent, and what the next region that asks becomes. */
    private static RegionPiece sent;
    private static VboRange sentTo;
    private static RegionGaps linking;
    public static long links;

    /** Corners the first buffer of an area has room for, as long as nothing is known, and at most. */
    static final int START = 1 << 18, MOST = 3 << 18;
    /** For each layer: what areas held lately, nearly the most of them. */
    static final int[] lately = new int[4];
    /** What all buffers of this area hold, and the most it was. Only the first one counts. */
    private int holds, held;

    /** Free places from front to back, none inside another. */
    private final List<long[]> gaps = new ArrayList<>();
    private VboRegion region;
    /** All regions of an area and a layer: the first belongs to OptiFine, the others to it. */
    private RegionGaps first = this, next;

    private RegionGaps() {}

    /** The hook found its places in Minecraft's VertexBuffer, and everything a further region needs in OptiFine's class. */
    public static void pieces() { pieces = true; }

    public static void chains() { chains = true; }

    /** A piece is about to be sent to its region. */
    public static void sends(RegionPiece piece, VboRange to) { sent = piece; sentTo = to; }

    /** OptiFine throws a region away. */
    public static void gone(Object known) {
        if (!(known instanceof RegionGaps)) return;
        RegionGaps gaps = (RegionGaps) known;
        if (gaps.first != gaps) return;
        if (chains && gaps.held > 0) learn(((RegionMaker) (Object) gaps.region).atw$layer(), gaps.held);
        RegionGaps one = gaps.next;
        gaps.next = null;
        for (; one != null; one = one.next) {
            one.region.deleteGlBuffers();
            furtherDeleted++;
        }
    }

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
        if (known == null && linking != null && linking.region == region) return linking;
        boolean ours = on && !MacOptions.mac() || known instanceof RegionGaps && (((RegionGaps) known).next != null || ((RegionGaps) known).first != known);
        if (ours == (known != null)) return known;
        List<VboRange> pieces = new ArrayList<>();
        if (!region.rangeList.isEmpty()) for (VboRange range = (VboRange) region.rangeList.getFirst().getItem(); range != null; range = range.getNext()) pieces.add(range);
        pieces.sort(Comparator.comparingInt(VboRange::getPosition));
        if (ours) {
            RegionGaps fresh = new RegionGaps();
            fresh.region = region;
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
            if (to < 0 && size > 0 && full(size) && elsewhere(region, data, range, size, now)) return;
            if (to >= 0) inGaps++;
            else if (size > 0) {
                atEnd++;
                RegionGrowth.before(region);
                if (chains && further && first == this && region.positionTop == 0) region.checkVboSize(begin(((RegionMaker) (Object) region).atw$layer()));
                to = region.positionTop;
                region.positionTop += size;
                if (region.positionTop > region.capacity) {
                    grown++;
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
        first.holds(size - had);
        // Also when nothing is left: many sides of a piece go when its neighbor appears.
        if (watcher != null) watcher.accept(range, data);
        if (size == 0) return;
        region.bindBuffer();
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) range.getPosition() * region.vertexBytes, data);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        longest = Math.max(longest, System.nanoTime() - now);
    }

    /** Not even the end has room. An empty region can grow, for there is nothing to copy. */
    private boolean full(int size) { return region.positionTop > 0 && RegionGrowth.apart(region.positionTop) + size > region.capacity; }

    /** Into another region of the area, or a new one. False: this one has to grow. */
    private boolean elsewhere(VboRegion region, ByteBuffer data, VboRange range, int size, long now) {
        if (!further || !pieces || !chains || sent == null || sentTo != range || !Ground.regions()) return false;
        RegionPiece piece = sent;
        RegionGaps to = first, last = first;
        for (; to != null; last = to, to = to.next) if (to != this && (to.rested(size, now) || !to.full(size))) break;
        if (to == null) to = last.link(size);
        int from = range.getPosition(), had = range.getSize();
        if (from >= 0) free(from, had, now);
        range.setPosition(-1);
        range.setSize(0);
        region.sizeUsed -= had;
        first.holds(-had);
        VboRange place = piece.atw$to(to.region);
        sentTo = place;
        to.write(to.region, data, place, now);
        return true;
    }

    private void holds(int more) { held = Math.max(held, holds += more); }

    /** A single large area counts for a while, so that most areas get along with one buffer. */
    static void learn(int layer, int held) { lately[layer] = Math.max(held, (int) (lately[layer] * 3L / 4)); }

    /** Every area has a lot of the first two layers. Of the others, water most of all, many have little. */
    static int begin(int layer) { return lately[layer] == 0 ? layer < 2 ? START : 0 : Math.max(RegionGrowth.LEAST, Math.min(MOST, lately[layer])); }

    /** One more region behind this one, as large as all until now together. */
    private RegionGaps link(int size) {
        RegionGaps more = new RegionGaps();
        more.region = ((RegionMaker) (Object) region).atw$more();
        more.first = first;
        linking = more;
        try { more.region.compactRanges(0); } finally { linking = null; }
        int all = 0;
        for (RegionGaps one = first; one != null; one = one.next) all += one.region.capacity;
        more.region.checkVboSize(Math.max(size, Math.max(RegionGrowth.LEAST, Math.min(MOST, all))));
        furtherGenerated++;
        links++;
        return next = more;
    }

    private boolean rested(int size, long now) {
        for (long[] gap : gaps) if (gap[1] >= size && now - gap[2] >= REST) return true;
        return false;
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

package com.atw.fast.still;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Quads that stand still, in one buffer. Who puts some in keeps their range; only what changed is sent again. A corner is 28 bytes, as Minecraft's ground has them: x y z
 * as floats, red green blue alpha as bytes, u v as floats, light as two shorts. Seven whole numbers in little-endian order.
 */
public final class QuadBank {
    public static final int CORNER = 7, QUAD = CORNER * 4, BYTES = QUAD * 4;
    private static final int STEP = 2;

    private ByteBuffer data = buffer(256);
    private boolean[] used = new boolean[256 / STEP];
    private int end, dirtyFrom = Integer.MAX_VALUE, dirtyTo, generation;

    private static ByteBuffer buffer(int quads) { return ByteBuffer.allocateDirect(quads * BYTES).order(ByteOrder.nativeOrder()); }

    /** Rises when there is more room: the graphics chip's copy has to be made anew. */
    public int generation() { return generation; }
    /** Quads there is room for. */
    public int capacity() { return used.length * STEP; }

    /** Writes COUNT quads and returns the place of the first. */
    public int put(int[] quads, int count) {
        if (count == 0) return -1;
        int blocks = (count + STEP - 1) / STEP, at = room(blocks), to = at * STEP * BYTES;
        Arrays.fill(used, at, at + blocks, true);
        for (int i = 0; i < count * QUAD; i++, to += 4) data.putInt(to, quads[i]);
        dirtyFrom = Math.min(dirtyFrom, at * STEP * BYTES);
        dirtyTo = Math.max(dirtyTo, to);
        end = Math.max(end, at + blocks);
        return at * STEP;
    }

    public void free(int first, int count) {
        if (first < 0 || count == 0) return;
        Arrays.fill(used, first / STEP, first / STEP + (count + STEP - 1) / STEP, false);
        while (end > 0 && !used[end - 1]) end--;
    }

    public void clear() {
        Arrays.fill(used, false);
        end = 0;
        dirtyFrom = Integer.MAX_VALUE;
        dirtyTo = 0;
    }

    /** Everything, for a new copy. */
    public ByteBuffer all() {
        dirtyFrom = Integer.MAX_VALUE;
        dirtyTo = 0;
        data.clear();
        return data;
    }

    /** What has to be sent, its position being its place in bytes. Null: nothing. */
    public ByteBuffer changed() {
        if (dirtyFrom >= dirtyTo) return null;
        // A view of its own: ends set on the buffer itself would hold for the next put too.
        ByteBuffer part = data.duplicate().order(ByteOrder.nativeOrder());
        part.clear();
        part.limit(dirtyTo).position(dirtyFrom);
        dirtyFrom = Integer.MAX_VALUE;
        dirtyTo = 0;
        return part;
    }

    private int room(int blocks) {
        int run = 0;
        for (int i = 0; i < used.length; i++) if (used[i]) run = 0; else if (++run == blocks) return i - blocks + 1;
        int first = used.length - run, size = Math.max(used.length * 2, first + blocks);
        ByteBuffer more = buffer(size * STEP);
        data.clear();
        more.put(data);
        data = more;
        used = Arrays.copyOf(used, size);
        generation++;
        return first;
    }
}

package com.atw.fast.crowd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * All labels of one texture in one buffer. Each label keeps a range; only the range of a label whose text changed is written and sent again, and a frame draws the
 * whole buffer. A corner is 24 bytes: x y u v as floats, color as four bytes, then the label's number, and the kind of quad (4 bits) with
 * its height (12 bits, 2048 is none) as two unsigned shorts.
 */
public final class LabelBank {
    public static final int STRIDE = 24, QUAD = STRIDE * 4;
    private static final int STEP = 8;

    private ByteBuffer data = buffer(1024);
    private boolean[] used = new boolean[1024 / STEP];
    private int end, dirtyFrom = Integer.MAX_VALUE, dirtyTo;
    /** Rises when the whole buffer moved: the graphics chip's copy has to be made anew. */
    private int generation;
    private long revision = 1;

    private static ByteBuffer buffer(int quads) { return ByteBuffer.allocateDirect(quads * QUAD).order(ByteOrder.nativeOrder()); }

    public int generation() { return generation; }
    /** Rises with every change. */
    public long revision() { return revision; }
    /** Everything from the first quad on, for a way out that keeps copies by revision. */
    public ByteBuffer all() { data.clear(); return data; }
    public int capacity() { return used.length * STEP * QUAD; }
    /** Quads to draw, holes included. */
    public int quads() { return end; }

    /** Writes the quads of one page and returns the first one's place, or -1 when there are none. */
    public int put(Quads q, int page, int label) {
        int n = 0;
        for (int i = 0; i < q.count; i++) if (q.page[i] == page) n++;
        if (n == 0) return -1;
        int blocks = (n + STEP - 1) / STEP, at = room(blocks), to = at * STEP * QUAD;
        Arrays.fill(used, at, at + blocks, true);
        for (int i = 0; i < q.count; i++) {
            if (q.page[i] != page) continue;
            int info = label & 0xFFFF | (q.kind[i] | Math.max(-2048, Math.min(2047, q.rise[i])) + 2048 << 4) << 16;
            for (int c = 0; c < 4; c++, to += STRIDE) {
                int from = i * Quads.FLOATS + c * 4;
                data.putFloat(to, q.corners[from]).putFloat(to + 4, q.corners[from + 1]).putFloat(to + 8, q.corners[from + 2]).putFloat(to + 12, q.corners[from + 3]);
                data.putInt(to + 16, q.rgba[i]).putInt(to + 20, ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? info : Integer.reverseBytes(info));
            }
        }
        blank(to, (at + blocks) * STEP * QUAD);
        touch(at * STEP * QUAD, (at + blocks) * STEP * QUAD);
        end = Math.max(end, (at + blocks) * STEP);
        return at * STEP;
    }

    /** Gives a range back. Its corners fall into one point until somebody writes there. */
    public void free(int first, int quads) {
        if (first < 0 || quads == 0) return;
        int from = first / STEP, to = from + (quads + STEP - 1) / STEP;
        Arrays.fill(used, from, to, false);
        blank(from * STEP * QUAD, to * STEP * QUAD);
        touch(from * STEP * QUAD, to * STEP * QUAD);
        while (end > 0 && !used[end / STEP - 1]) end -= STEP;
    }

    public void clear() {
        Arrays.fill(used, false);
        end = 0;
        revision++;
        dirtyFrom = Integer.MAX_VALUE;
        dirtyTo = 0;
    }

    /** What has to be sent, or null. The buffer is the bank's own: read it before the next change. */
    public ByteBuffer changed() {
        int to = Math.min(dirtyTo, end * QUAD);
        if (dirtyFrom >= to) { dirtyFrom = Integer.MAX_VALUE; dirtyTo = 0; return null; }
        ByteBuffer part = data.duplicate().order(ByteOrder.nativeOrder());
        part.limit(to).position(dirtyFrom);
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
        more.clear();
        data = more;
        used = Arrays.copyOf(used, size);
        generation++;
        touch(0, Math.max(end * STEP, first * STEP) * QUAD);
        return first;
    }

    private void blank(int from, int to) { for (int i = from; i < to; i += 4) data.putInt(i, 0); }

    private void touch(int from, int to) { revision++; dirtyFrom = Math.min(dirtyFrom, from); dirtyTo = Math.max(dirtyTo, to); }
}

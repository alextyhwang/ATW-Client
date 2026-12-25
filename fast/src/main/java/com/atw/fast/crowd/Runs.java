package com.atw.fast.crowd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Who shows which finished model where, for the newer versions: there the game owns the draws, and copies of a model ride along with one of them. A rider is one model in one
 * such draw, with a record of {@link #STRIDE} bytes for each copy:
 * <pre>
 *  0  float4 x 3  rows of the matrix from the model to the place seen from the eye
 * 48  short2      block and sky light
 * 52  short2      the place in the picture of flashes (hit, about to explode)
 * 56  ubyte4      a color, red first
 * </pre>
 */
public final class Runs {
    public static final int INTS = 15, STRIDE = INTS * 4;

    public static final class Run {
        /** The number the model has with whoever keeps it. */
        public int model;
        private int[] data = new int[INTS * 4];
        private int count, first;
        public int count() { return count; }
        /** Where its records begin, once {@link Runs#write} is done. */
        public int first() { return first; }

        /** The next copy. Returns where its twelve numbers of the matrix go in {@link #data}. */
        public int add(int light, int overlay, int color) {
            int at = count * INTS;
            if (at == data.length) data = Arrays.copyOf(data, at * 2);
            data[at + 12] = light;
            data[at + 13] = overlay;
            data[at + 14] = color;
            count++;
            return at;
        }

        public void row(int at, float x, float y, float z, float w) {
            data[at] = Float.floatToRawIntBits(x);
            data[at + 1] = Float.floatToRawIntBits(y);
            data[at + 2] = Float.floatToRawIntBits(z);
            data[at + 3] = Float.floatToRawIntBits(w);
        }
    }

    private final ArrayList<Run> pool = new ArrayList<Run>();
    private int used, sent;
    private ByteBuffer out = ByteBuffer.allocateDirect(256 * STRIDE).order(ByteOrder.LITTLE_ENDIAN);

    /** The run of a model among those that ride along with one draw. */
    public Run of(List<Run> riders, int model) {
        // The same thing often comes several times in a row.
        for (int i = riders.size() - 1; i >= 0; i--) if (riders.get(i).model == model) return riders.get(i);
        if (used == pool.size()) pool.add(new Run());
        Run run = pool.get(used++);
        run.model = model;
        run.count = run.first = 0;
        riders.add(run);
        return run;
    }

    public boolean waiting() { return sent < used; }

    /** All records since the last time, run by run, numbered from 0. Valid until the next call. */
    public ByteBuffer write() {
        int all = 0;
        for (int i = sent; i < used; i++) all += pool.get(i).count;
        if (out.capacity() < all * STRIDE) out = ByteBuffer.allocateDirect(all * STRIDE * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.clear();
        java.nio.IntBuffer ints = out.asIntBuffer();
        for (int at = 0; sent < used; sent++) {
            Run run = pool.get(sent);
            run.first = at;
            at += run.count;
            ints.put(run.data, 0, run.count * INTS);
        }
        out.limit(all * STRIDE);
        return out;
    }

    /** The frame is drawn: every run can be used again. */
    public void clear() { used = sent = 0; }
}

package com.atw.fast.crowd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Bodies for the newer versions: finished models whose parts each stand in a place of their own. They ride along with the game's draws as {@link Runs} do, but a copy has one
 * record for each of its parts, in a uniform block of vec4, four for each part ({@link CopyShader#bones}):
 * <pre>
 * 0 to 2  rows of the matrix from the part to the place seen from the eye, all 0 for a part nobody sees
 * 3       light (block + 256 * sky), place in the picture of flashes (across + 256 * down), color (red + 256 * green, blue + 256 * alpha)
 * </pre>
 * Numbers that small are exact in a float.
 */
public final class Bones {
    /** Parts in one block: 16 KB, what every graphics card gives. */
    public static final int BLOCK = 256;
    private static final int FLOATS = 16, BYTES = FLOATS * 4;

    /** One model in one draw. */
    public static final class Run {
        /** The number the model has with whoever keeps it. */
        public int model;
        private int parts, count, first, step;
        private float[] data = new float[16 * FLOATS];
        public int count() { return count; }
        /** How many copies one block holds. */
        public int most() { return BLOCK / parts; }
        /** Where the block with this copy and the next ones begins, in bytes, once {@link Bones#write} is done. */
        public int block(int copy) { return first + copy / most() * step; }

        /** The next copy: m holds twelve numbers for each part ({@link Pose}). */
        public void add(float[] m, boolean[] seen, int light, int overlay, int argb) {
            int at = count * parts * FLOATS;
            if (at + parts * FLOATS > data.length) data = Arrays.copyOf(data, Math.max(data.length * 2, at + parts * FLOATS));
            float bright = (light & 255) + (light >> 16 & 255) * 256, flash = (overlay & 255) + (overlay >> 16 & 255) * 256;
            float redGreen = (argb >> 16 & 255) + (argb >> 8 & 255) * 256, blueAlpha = (argb & 255) + (argb >>> 24) * 256;
            for (int part = 0; part < parts; part++, at += FLOATS) {
                if (seen[part]) System.arraycopy(m, part * Pose.SIZE, data, at, Pose.SIZE); else Arrays.fill(data, at, at + Pose.SIZE, 0);
                data[at + 12] = bright;
                data[at + 13] = flash;
                data[at + 14] = redGreen;
                data[at + 15] = blueAlpha;
            }
            count++;
        }
    }

    private final ArrayList<Run> pool = new ArrayList<Run>();
    private int used, sent;
    private ByteBuffer out = ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.LITTLE_ENDIAN);

    /** The run of a model with so many parts, {@link #BLOCK} at most, among those that ride along with one draw. */
    public Run of(List<Run> riders, int model, int parts) {
        for (int i = riders.size() - 1; i >= 0; i--) if (riders.get(i).model == model) return riders.get(i);
        if (used == pool.size()) pool.add(new Run());
        Run run = pool.get(used++);
        run.model = model;
        run.parts = parts;
        run.count = 0;
        riders.add(run);
        return run;
    }

    /** All blocks since the last time, each at a multiple of align bytes. Valid until the next call. A shader sees a whole block, so behind the last one needs to be room for one more. */
    public ByteBuffer write(int align) {
        int all = 0;
        for (int i = sent; i < used; i++) {
            Run run = pool.get(i);
            run.first = all;
            run.step = (run.most() * run.parts * BYTES + align - 1) / align * align;
            int full = run.count / run.most(), rest = run.count % run.most() * run.parts * BYTES;
            all += full * run.step + (rest + align - 1) / align * align;
        }
        if (out.capacity() < all) out = ByteBuffer.allocateDirect(all * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.clear();
        java.nio.FloatBuffer floats = out.asFloatBuffer();
        for (; sent < used; sent++) {
            Run run = pool.get(sent);
            for (int copy = 0; copy < run.count; copy += run.most()) {
                floats.position(run.block(copy) / 4);
                floats.put(run.data, copy * run.parts * FLOATS, Math.min(run.most(), run.count - copy) * run.parts * FLOATS);
            }
        }
        out.limit(all);
        return out;
    }

    /** The frame is drawn: every run can be used again. */
    public void clear() { used = sent = 0; }
}

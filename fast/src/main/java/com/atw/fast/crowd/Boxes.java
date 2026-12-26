package com.atw.fast.crowd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * A stream of boxes, written anew in each frame, one record per box of {@link #STRIDE} bytes, little endian:
 * <pre>
 *  0  float4 x 3  rows of the matrix from the unit cube to the place seen from the eye
 * 48  ushort2     where the texture begins in the atlas
 * 52  ushort2     the box's u v in the model's texels
 * 56  ubyte4      its width, height, depth in texels, and its turn: of parts in one plane the one with the later turn is seen
 * 60  ushort2     texels of the atlas for one of the model, in 1/256
 * 64  ubyte4      color, red first
 * 68  ubyte4      block light and sky light (0 to 240), strength of the flash of a hit, {@link #SEEN_THROUGH} and other marks
 * 72  ubyte4      color it takes where the world hides it, alpha 0 for never
 * 76  float       the ground: what lies lower is lifted up to it, {@link #NO_GROUND} for nothing
 * </pre>
 * For shapes without a texture (outlines) the bytes 48 to 60 hold the middle of the living thing as float3.
 */
public final class Boxes {
    public static final int INTS = 20, STRIDE = INTS * 4;
    /** Marks: drawn before the whole world; no blending with what is behind; shown in front of everything; all there is of somebody. */
    public static final int SEEN_THROUGH = 1, SOLID = 2, FRONT = 4, WHOLE = 8;

    /** Whoever shows through the world must not show through the ground they stand on. */
    public static final float NO_GROUND = -1e9F;

    private int[] data;
    private int end;
    private ByteBuffer out;
    private IntBuffer ints;

    public Boxes(int room) { data = new int[room * INTS]; }

    public int count() { return end / INTS; }
    public void clear() { end = 0; }

    /** m[at] is the part's matrix. */
    public void add(Shape s, float[] m, int at, int slot, int texels, int color, int state, int hidden, int turn, float ground) {
        if (end == data.length) data = Arrays.copyOf(data, end * 2);
        int[] d = data;
        int i = end;
        matrix(s, m, at, d, i);
        d[i + 12] = slot;
        d[i + 13] = s.texture;
        d[i + 14] = s.size | turn << 24;
        d[i + 15] = texels;
        d[i + 16] = color;
        d[i + 17] = state;
        d[i + 18] = hidden;
        d[i + 19] = Float.floatToRawIntBits(ground);
        end = i + INTS;
    }

    /** A box of an outline, without a texture: the part as it stands, all of it grown around the living thing's middle. */
    public void plain(Shape s, float[] m, int at, float grow, float midX, float midY, float midZ, int color, int state, float ground) {
        if (end == data.length) data = Arrays.copyOf(data, end * 2);
        int[] d = data;
        int i = end;
        matrix(s, m, at, d, i);
        if (grow != 1) for (int k = 0; k < 12; k++) {
            float value = Float.intBitsToFloat(d[i + k]) * grow;
            if (k % 4 == 3) value += (k == 3 ? midX : k == 7 ? midY : midZ) * (1 - grow);
            d[i + k] = Float.floatToRawIntBits(value);
        }
        d[i + 12] = Float.floatToRawIntBits(midX);
        d[i + 13] = Float.floatToRawIntBits(midY);
        d[i + 14] = Float.floatToRawIntBits(midZ);
        d[i + 15] = 0;
        d[i + 16] = color;
        d[i + 17] = state;
        d[i + 18] = 0;
        d[i + 19] = Float.floatToRawIntBits(ground);
        end = i + INTS;
    }

    private static void matrix(Shape s, float[] m, int at, int[] d, int i) {
        float x = s.x, y = s.y, z = s.z;
        for (int row = 0; row < 3; row++, at += 4, i += 4) {
            float a = m[at], b = m[at + 1], c = m[at + 2];
            d[i] = Float.floatToRawIntBits(a * s.w);
            d[i + 1] = Float.floatToRawIntBits(b * s.h);
            d[i + 2] = Float.floatToRawIntBits(c * s.d);
            d[i + 3] = Float.floatToRawIntBits(a * x + b * y + c * z + m[at + 3]);
        }
    }

    /** All records for the graphics chip. Valid until the next change. */
    public ByteBuffer bytes() {
        if (out == null || out.capacity() < end * 4) {
            out = ByteBuffer.allocateDirect(Math.max(end, data.length) * 4).order(ByteOrder.LITTLE_ENDIAN);
            ints = out.asIntBuffer();
        }
        ints.clear();
        ints.put(data, 0, end);
        out.clear();
        out.limit(end * 4);
        return out;
    }

    public static int state(int block, int sky, float flash, int marks) { return block & 255 | (sky & 255) << 8 | Math.round(flash * 255) << 16 | marks << 24; }
    public static int color(float r, float g, float b, float a) { return Math.round(r * 255) | Math.round(g * 255) << 8 | Math.round(b * 255) << 16 | Math.round(a * 255) << 24; }
}

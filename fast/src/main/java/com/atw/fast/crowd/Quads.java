package com.atw.fast.crowd;

import java.util.Arrays;

/** Flat quads of one label: corners in the label's own pixels, the place in the texture, color; alpha is that of the pass through walls, the other one is solid. Grows, never shrinks. */
public final class Quads {
    /** x y u v of a corner, four corners a quad. */
    public static final int FLOATS = 16;
    /** Kinds: what stands behind the text and shows only in the pass through walls, letters, and lines through or under them. */
    public static final int PLATE = 0, LETTER = 1, LINE = 2;
    /** Added to a kind: it lies behind the letters of its own label, in the same plane. */
    public static final int BEHIND = 4;
    /** Added to a kind: not in the pass through walls. */
    public static final int CLEAR = 8;

    float[] corners = new float[FLOATS * 32];
    int[] rgba = new int[32];
    byte[] kind = new byte[32];
    /** Which texture: -1 the plain letters, else a page of 256 signs. */
    short[] page = new short[32];
    /** How far it stands before its label in the pass where the name is in view, in 1/256 of a label's pixel. */
    short[] rise = new short[32];
    /** What the next quads get. */
    public int lift;
    int count;

    public int count() { return count; }
    public void clear() { count = 0; }
    public int page(int quad) { return page[quad]; }
    /** Number PART (x y u v) of a corner. */
    public float corner(int quad, int corner, int part) { return corners[quad * FLOATS + corner * 4 + part]; }
    /** Red in the lowest byte. */
    public int color(int quad) { return rgba[quad]; }
    /** A letter, not a line through or under it, which has no picture. */
    public boolean letter(int quad) { return (kind[quad] & 3) == LETTER; }

    void quad(int what, int from, int color, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, float u0, float v0, float u1, float v1) {
        if (count == kind.length) {
            corners = Arrays.copyOf(corners, corners.length * 2);
            rgba = Arrays.copyOf(rgba, count * 2);
            kind = Arrays.copyOf(kind, count * 2);
            page = Arrays.copyOf(page, count * 2);
            rise = Arrays.copyOf(rise, count * 2);
        }
        float[] c = corners;
        int i = count * FLOATS;
        c[i] = x0; c[i + 1] = y0; c[i + 2] = u0; c[i + 3] = v0;
        c[i + 4] = x1; c[i + 5] = y1; c[i + 6] = u0; c[i + 7] = v1;
        c[i + 8] = x2; c[i + 9] = y2; c[i + 10] = u1; c[i + 11] = v1;
        c[i + 12] = x3; c[i + 13] = y3; c[i + 14] = u1; c[i + 15] = v0;
        rgba[count] = color;
        kind[count] = (byte) what;
        rise[count] = (short) lift;
        page[count++] = (short) from;
    }

    /** The page plates stand on, by themselves and before all others: they have no picture, and show under letters. */
    public static final int PLATES = -2;

    /** A plate behind the text. Colors are red in the lowest byte, alpha in the highest, as the graphics chip reads them. */
    public void plate(float left, float top, float right, float bottom, int color) {
        quad(PLATE, PLATES, color, left, top, left, bottom, right, bottom, right, top, 0, 0, 0, 0);
    }

    /** The same letters at the same places, whatever their alpha is? The two passes of a label differ in nothing else. */
    public static boolean same(Quads a, int from, int to, Quads b, int other) {
        for (int i = from; i < to; i++, other++) {
            if (a.kind[i] != b.kind[other] || a.page[i] != b.page[other] || (a.rgba[i] ^ b.rgba[other]) << 8 != 0) return false;
            for (int k = 0; k < FLOATS; k++) if (a.corners[i * FLOATS + k] != b.corners[other * FLOATS + k]) return false;
        }
        return true;
    }

    public boolean same(Quads b) {
        if (b.count != count) return false;
        for (int i = 0; i < count; i++) if (rgba[i] != b.rgba[i] || rise[i] != b.rise[i]) return false;
        return same(this, 0, count, b, 0);
    }

    public Quads copy() {
        Quads q = new Quads();
        q.corners = Arrays.copyOf(corners, Math.max(1, count) * FLOATS);
        q.rgba = Arrays.copyOf(rgba, Math.max(1, count));
        q.kind = Arrays.copyOf(kind, Math.max(1, count));
        q.page = Arrays.copyOf(page, Math.max(1, count));
        q.rise = Arrays.copyOf(rise, Math.max(1, count));
        q.count = count;
        return q;
    }

    /** The heights of the same quads of another pass, from the given one on. */
    public void raise(Quads from, int at) { System.arraycopy(from.rise, 0, rise, at, from.count); }

    public void drop(int from) { count = from; }
}

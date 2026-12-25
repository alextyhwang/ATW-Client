package com.atw.fast.still;

import java.util.Arrays;

/** Writes quads for a {@link QuadBank}, all with one light. */
public final class Pen {
    private int[] quads = new int[QuadBank.QUAD * 32];
    private int at, light;

    public Pen begin(int light) {
        at = 0;
        this.light = light;
        return this;
    }

    public int count() { return at / QuadBank.QUAD; }
    public int[] quads() { return quads; }

    /** COLOR has red in the lowest byte, as the graphics chip reads it. */
    public void corner(Pose pose, double x, double y, double z, float u, float v, int color) {
        if (at + QuadBank.CORNER > quads.length) quads = Arrays.copyOf(quads, quads.length * 2);
        quads[at++] = Float.floatToRawIntBits((float) pose.x(x, y, z));
        quads[at++] = Float.floatToRawIntBits((float) pose.y(x, y, z));
        quads[at++] = Float.floatToRawIntBits((float) pose.z(x, y, z));
        quads[at++] = color;
        quads[at++] = Float.floatToRawIntBits(u);
        quads[at++] = Float.floatToRawIntBits(v);
        quads[at++] = light;
    }

    /** White, as dark as SHADE. */
    public static int gray(float shade) {
        int part = Math.round(shade * 255);
        return 0xFF000000 | part << 16 | part << 8 | part;
    }

    /** A color, red in the lowest byte, made as dark as SHADE. */
    public static int shaded(int color, float shade) {
        return color & 0xFF000000 | Math.round((color >> 16 & 255) * shade) << 16 | Math.round((color >> 8 & 255) * shade) << 8 | Math.round((color & 255) * shade);
    }
}

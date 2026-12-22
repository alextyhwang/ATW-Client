package com.atw.modern.game;

/** Rectangles with a color, and perhaps a picture, at each corner. They reach the game as one shape. */
public final class Batch {
    float[] at = new float[1024];
    int[] colors = new int[256];
    int corners;
    float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;

    public void clear() {
        corners = 0;
        left = top = Float.MAX_VALUE;
        right = bottom = -Float.MAX_VALUE;
    }

    public boolean empty() {
        return corners == 0;
    }

    public void corner(float x, float y, float u, float v, int argb) {
        if (corners == colors.length) {
            at = java.util.Arrays.copyOf(at, at.length * 2);
            colors = java.util.Arrays.copyOf(colors, colors.length * 2);
        }
        int i = corners * 4;
        at[i] = x;
        at[i + 1] = y;
        at[i + 2] = u;
        at[i + 3] = v;
        colors[corners++] = argb;
        left = Math.min(left, x);
        right = Math.max(right, x);
        top = Math.min(top, y);
        bottom = Math.max(bottom, y);
    }

    /** Colors go left top, right top, right bottom, left bottom. */
    public void quad(float x1, float y1, float x2, float y2, int a, int b, int c, int d) {
        corner(x1, y1, 0, 0, a);
        corner(x1, y2, 0, 0, d);
        corner(x2, y2, 0, 0, c);
        corner(x2, y1, 0, 0, b);
    }

    public void picture(float x1, float y1, float x2, float y2, float u1, float v1, float u2, float v2, int argb) {
        corner(x1, y1, u1, v1, argb);
        corner(x1, y2, u1, v2, argb);
        corner(x2, y2, u2, v2, argb);
        corner(x2, y1, u2, v1, argb);
    }
}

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

    /** Corners kept to be added again elsewhere, with what they take up. */
    public record Part(float[] at, int[] colors, float left, float top, float right, float bottom) {}

    public int size() { return corners; }

    /** Takes out all corners from this one on. What the batch takes up may stay larger than it is; the next clear ends that. */
    public Part cut(int from) {
        float l = Float.MAX_VALUE, t = Float.MAX_VALUE, r = -Float.MAX_VALUE, b = -Float.MAX_VALUE;
        for (int i = from; i < corners; i++) {
            l = Math.min(l, at[4 * i]);
            r = Math.max(r, at[4 * i]);
            t = Math.min(t, at[4 * i + 1]);
            b = Math.max(b, at[4 * i + 1]);
        }
        Part part = new Part(java.util.Arrays.copyOfRange(at, 4 * from, 4 * corners), java.util.Arrays.copyOfRange(colors, from, corners), l, t, r, b);
        corners = from;
        return part;
    }

    public void add(Part part, float x, float y) {
        int more = part.colors.length;
        if (more == 0) return;
        while (corners + more > colors.length) {
            at = java.util.Arrays.copyOf(at, at.length * 2);
            colors = java.util.Arrays.copyOf(colors, colors.length * 2);
        }
        System.arraycopy(part.colors, 0, colors, corners, more);
        float[] from = part.at;
        for (int i = 0, to = 4 * corners; i < from.length; i += 4, to += 4) {
            at[to] = from[i] + x;
            at[to + 1] = from[i + 1] + y;
            at[to + 2] = from[i + 2];
            at[to + 3] = from[i + 3];
        }
        corners += more;
        left = Math.min(left, part.left + x);
        right = Math.max(right, part.right + x);
        top = Math.min(top, part.top + y);
        bottom = Math.max(bottom, part.bottom + y);
    }

    /** A straight line, as one turned rectangle. */
    public void line(double x1, double y1, double x2, double y2, double thick, int argb) {
        double dx = x2 - x1, dy = y2 - y1, length = Math.sqrt(dx * dx + dy * dy);
        if (length < 0.01 || length > 20000) return;
        float sideX = (float) (-dy / length * thick / 2), sideY = (float) (dx / length * thick / 2);
        corner((float) x1 - sideX, (float) y1 - sideY, 0, 0, argb);
        corner((float) x1 + sideX, (float) y1 + sideY, 0, 0, argb);
        corner((float) x2 + sideX, (float) y2 + sideY, 0, 0, argb);
        corner((float) x2 - sideX, (float) y2 - sideY, 0, 0, argb);
    }

    /** Colors go left top, right top, right bottom, left bottom. */
    public void quad(float x1, float y1, float x2, float y2, int a, int b, int c, int d) {
        corner(x1, y1, 0, 0, a);
        corner(x1, y2, 0, 0, d);
        corner(x2, y2, 0, 0, c);
        corner(x2, y1, 0, 0, b);
    }

    /** The part that counts when the game decides what lies over what, without a shadow around it. */
    public void core(float x1, float y1, float x2, float y2) {
        left = x1;
        top = y1;
        right = x2;
        bottom = y2;
    }

    /** Draws the shapes over each other into a picture of their own, w by h, as the game would on the screen. */
    public void paint(float[] rgba, int w, int h) {
        for (int i = 0; i + 3 < corners; i += 4) {
            float x1 = at[4 * i], y1 = at[4 * i + 1], x2 = at[4 * i + 8], y2 = at[4 * i + 9];
            int a = colors[i], d = colors[i + 1], c = colors[i + 2], b = colors[i + 3];
            for (int y = Math.max(0, Math.round(y1)); y < Math.min(h, Math.round(y2)); y++) for (int x = Math.max(0, Math.round(x1)); x < Math.min(w, Math.round(x2)); x++) {
                float u = Math.max(0, Math.min(1, (x + 0.5f - x1) / (x2 - x1))), v = Math.max(0, Math.min(1, (y + 0.5f - y1) / (y2 - y1)));
                float alpha = between(a, b, c, d, 24, u, v) / 255;
                int to = 4 * (y * w + x);
                for (int part = 0; part < 3; part++) rgba[to + part] = between(a, b, c, d, 16 - 8 * part, u, v) * alpha + rgba[to + part] * (1 - alpha);
                rgba[to + 3] = alpha + rgba[to + 3] * (1 - alpha);
            }
        }
    }

    private static float between(int a, int b, int c, int d, int shift, float u, float v) {
        float top = (a >>> shift & 255) * (1 - u) + (b >>> shift & 255) * u, bottom = (d >>> shift & 255) * (1 - u) + (c >>> shift & 255) * u;
        return top * (1 - v) + bottom * v;
    }

    public void picture(float x1, float y1, float x2, float y2, float u1, float v1, float u2, float v2, int argb) {
        corner(x1, y1, u1, v1, argb);
        corner(x1, y2, u1, v2, argb);
        corner(x2, y2, u2, v2, argb);
        corner(x2, y1, u2, v1, argb);
    }
}

package com.atw.fast.crowd;

/** One cuboid of a model: its corners in the part's own space and its place in the texture, by the rule all of Minecraft's boxes follow. */
public final class Shape {
    /** Corners of a cube in the order x y z, how often depth and width go into u, depth and height into v, the normal, and the way inside its picture. */
    private static final int FLOATS = 12;
    static final float[] CUBE = cube();
    public static final int CORNERS = 24, CORNER = FLOATS * 4;

    final float x, y, z, w, h, d;
    final int texture, size;

    /** From and to in blocks, x turned round when mirrored; u v and the sizes in the model's own texels. */
    public Shape(float x1, float y1, float z1, float x2, float y2, float z2, boolean mirror, int u, int v, int width, int height, int depth) {
        x = mirror ? x2 : x1;
        w = mirror ? x1 - x2 : x2 - x1;
        y = y1;
        h = y2 - y1;
        z = z1;
        d = z2 - z1;
        texture = u | v << 16;
        size = width | height << 8 | depth << 16;
    }

    /** Whether a corner of the game's own model is where this rule puts it. Asked for all 24 before a model is trusted. */
    public boolean has(float px, float py, float pz, float u, float v) {
        int width = size & 255, height = size >> 8 & 255, depth = size >> 16;
        for (int i = 0; i < CUBE.length; i += FLOATS) {
            if (Math.abs(x + CUBE[i] * w - px) > 1e-5 || Math.abs(y + CUBE[i + 1] * h - py) > 1e-5 || Math.abs(z + CUBE[i + 2] * d - pz) > 1e-5) continue;
            float mu = (texture & 0xFFFF) + CUBE[i + 3] * depth + CUBE[i + 4] * width, mv = (texture >> 16) + CUBE[i + 5] * depth + CUBE[i + 6] * height;
            if (Math.abs(mu - u) < 0.01 && Math.abs(mv - v) < 0.01) return true;
        }
        return false;
    }

    public static float[] mesh() { return CUBE.clone(); }

    /** Where one of the six sides, in the order of {@link #mesh}, lies in the model's texture: smallest u v, then largest. */
    float[] side(int side) {
        int width = size & 255, height = size >> 8 & 255, depth = size >> 16;
        float[] at = {9e9F, 9e9F, -9e9F, -9e9F};
        for (int i = side * 4 * FLOATS; i < (side + 1) * 4 * FLOATS; i += FLOATS) {
            float u = (texture & 0xFFFF) + CUBE[i + 3] * depth + CUBE[i + 4] * width, v = (texture >> 16) + CUBE[i + 5] * depth + CUBE[i + 6] * height;
            at[0] = Math.min(at[0], u); at[1] = Math.min(at[1], v); at[2] = Math.max(at[2], u); at[3] = Math.max(at[3], v);
        }
        return at;
    }

    private static float[] cube() {
        // Four corners a face as ModelBox lists them, then u1 v1 u2 v2, each as (times depth, times width or height).
        int[][] faces = {
                {1,0,1, 1,0,0, 1,1,0, 1,1,1,  1,1, 1,0, 2,1, 1,1,  1,0,0},
                {0,0,0, 0,0,1, 0,1,1, 0,1,0,  0,0, 1,0, 1,0, 1,1, -1,0,0},
                {1,0,1, 0,0,1, 0,0,0, 1,0,0,  1,0, 0,0, 1,1, 1,0,  0,-1,0},
                {1,1,0, 0,1,0, 0,1,1, 1,1,1,  1,1, 1,0, 1,2, 0,0,  0,1,0},
                {1,0,0, 0,0,0, 0,1,0, 1,1,0,  1,0, 1,0, 1,1, 1,1,  0,0,-1},
                {0,0,1, 1,0,1, 1,1,1, 0,1,1,  2,1, 1,0, 2,2, 1,1,  0,0,1}};
        float[] out = new float[CORNERS * FLOATS];
        int at = 0;
        for (int[] f : faces) for (int c = 0; c < 4; c++) {
            boolean right = c == 0 || c == 3, low = c > 1, down = f[14] * 2 + f[15] > f[18] * 2 + f[19];
            int u = right ? 16 : 12, v = low ? 18 : 14;
            for (int k = 0; k < 3; k++) out[at++] = f[c * 3 + k];
            out[at++] = f[u]; out[at++] = f[u + 1]; out[at++] = f[v]; out[at++] = f[v + 1];
            for (int k = 0; k < 3; k++) out[at++] = f[20 + k];
            out[at++] = right ? -1 : 1;
            out[at++] = low != down ? -1 : 1;
        }
        return out;
    }
}

package com.atw.fast.crowd;

/** Matrices of three rows and four columns, x y z and the place, kept in one array one behind the other. */
public final class Pose {
    public static final int SIZE = 12;
    private static final int STEPS = 4096;
    private static final float[] SIN = new float[STEPS + STEPS / 4 + 2];
    static { for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(i * 2 * Math.PI / STEPS); }

    private Pose() {}

    /** Between two steps of the table, to six digits. */
    static float sin(float angle) { return look(angle * (float) (STEPS / (2 * Math.PI)), 0); }
    static float cos(float angle) { return look(angle * (float) (STEPS / (2 * Math.PI)), STEPS / 4); }
    private static float look(float at, int more) {
        int i = (int) at;
        if (at < i) i--;
        float part = at - i;
        i = (i & STEPS - 1) + more;
        return SIN[i] + (SIN[i + 1] - SIN[i]) * part;
    }

    /** A living thing: at x y z from the eye, turned by yaw degrees, scaled, upside down as all old models are, lift in blocks before the scale. */
    public static void stand(float[] m, double x, double y, double z, float yaw, float scale, float lift) {
        float turn = (180 - yaw) * (float) (Math.PI / 180), c = cos(turn) * scale, s = sin(turn) * scale;
        m[0] = -c; m[1] = 0; m[2] = s; m[3] = (float) x;
        m[4] = 0; m[5] = -scale; m[6] = 0; m[7] = (float) y + scale * lift;
        m[8] = s; m[9] = 0; m[10] = c; m[11] = (float) z;
    }

    /** out[to] = a[at] * b[from]. */
    public static void times(float[] out, int to, float[] a, int at, float[] b, int from) {
        for (int row = 0; row < 12; row += 4) for (int c = 0; c < 4; c++)
            out[to + row + c] = a[at + row] * b[from + c] + a[at + row + 1] * b[from + 4 + c] + a[at + row + 2] * b[from + 8 + c] + (c == 3 ? a[at + row + 3] : 0);
    }

    /** out[at] = m * place * turn by z, then y, then x: how a part hangs on its model. */
    public static void part(float[] m, float[] out, int at, float px, float py, float pz, float ax, float ay, float az) { part(m, 0, out, at, px, py, pz, ax, ay, az); }

    /** The same with m beginning at from. It can be the same array as out. */
    public static void part(float[] m, int from, float[] out, int at, float px, float py, float pz, float ax, float ay, float az) {
        float r00 = 1, r01 = 0, r02 = 0, r10 = 0, r11 = 1, r12 = 0, r20 = 0, r21 = 0, r22 = 1;
        if (ay != 0 || az != 0) {
            float cx = 1, sx = 0, cy = 1, sy = 0, cz = 1, sz = 0;
            if (ax != 0) { cx = cos(ax); sx = sin(ax); }
            if (ay != 0) { cy = cos(ay); sy = sin(ay); }
            if (az != 0) { cz = cos(az); sz = sin(az); }
            r00 = cz * cy; r01 = cz * sy * sx - sz * cx; r02 = cz * sy * cx + sz * sx;
            r10 = sz * cy; r11 = sz * sy * sx + cz * cx; r12 = sz * sy * cx - cz * sx;
            r20 = -sy; r21 = cy * sx; r22 = cy * cx;
        } else if (ax != 0) { r11 = r22 = cos(ax); r21 = sin(ax); r12 = -r21; }
        for (int row = 0; row < 12; row += 4) {
            float a = m[from + row], b = m[from + row + 1], c = m[from + row + 2];
            out[at + row] = a * r00 + b * r10 + c * r20;
            out[at + row + 1] = a * r01 + b * r11 + c * r21;
            out[at + row + 2] = a * r02 + b * r12 + c * r22;
            out[at + row + 3] = a * px + b * py + c * pz + m[from + row + 3];
        }
    }

    /** m[at] made larger or smaller along the part's own axes. */
    public static void scale(float[] m, int at, float x, float y, float z) {
        for (int row = at; row < at + 12; row += 4) { m[row] *= x; m[row + 1] *= y; m[row + 2] *= z; }
    }

    /** Widens to (smallest x y z, then largest) by the box at b[from] (the same six numbers) as it stands after m[at]. */
    public static void widen(float[] m, int at, float[] b, int from, float[] to) {
        float x = (b[from] + b[from + 3]) / 2, y = (b[from + 1] + b[from + 4]) / 2, z = (b[from + 2] + b[from + 5]) / 2, w = b[from + 3] - x, h = b[from + 4] - y, d = b[from + 5] - z;
        for (int i = 0; i < 3; i++, at += 4) {
            float middle = m[at] * x + m[at + 1] * y + m[at + 2] * z + m[at + 3], half = Math.abs(m[at]) * w + Math.abs(m[at + 1]) * h + Math.abs(m[at + 2]) * d;
            to[i] = Math.min(to[i], middle - half);
            to[i + 3] = Math.max(to[i + 3], middle + half);
        }
    }
}

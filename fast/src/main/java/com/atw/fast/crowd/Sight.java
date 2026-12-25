package com.atw.fast.crowd;

/** Whether somebody is wholly behind solid blocks. Rays from the eye to a grid of points on them; the first one that gets through ends it. */
public final class Sight {
    public interface Blocks {
        /** A full block nobody can look through or past. Unknown ground is not. */
        boolean solid(int x, int y, int z);
    }

    /** Nearer to each other than half a block, so that a hole of one block is hit even from the side. */
    private static final double STEP = 0.45;

    private Sight() {}

    /** The one stands at x y z, is high and wide in blocks, and may have moved by margin until this is asked again. */
    public static boolean hidden(Blocks blocks, double ex, double ey, double ez, double x, double y, double z, double high, double wide, double margin) {
        double dx = x - ex, dz = z - ez, far = Math.sqrt(dx * dx + dz * dz), half = wide / 2 + margin;
        if (far < half + 1) return false;
        // Across the line of sight, once through their middle and once through the side turned to the eye.
        double sx = -dz / far, sz = dx / far;
        int across = (int) Math.ceil(2 * half / STEP), up = (int) Math.ceil((high + 2 * margin) / STEP);
        for (int side = 0; side < 2; side++) {
            double mx = x - dx / far * half * side, mz = z - dz / far * half * side;
            for (int i = 0; i <= across; i++) {
                // From the middle outwards: whoever is in view is mostly so there.
                double a = ((i & 1) == 0 ? i / 2 : -(i + 1) / 2) * STEP;
                for (int k = 0; k <= up; k++) if (open(blocks, ex, ey, ez, mx + sx * a, y - margin + (up - k) * STEP, mz + sz * a)) return false;
            }
        }
        return true;
    }

    /** No solid block between the two points. */
    static boolean open(Blocks blocks, double x, double y, double z, double tx, double ty, double tz) {
        int bx = floor(x), by = floor(y), bz = floor(z), ex = floor(tx), ey = floor(ty), ez = floor(tz);
        double dx = tx - x, dy = ty - y, dz = tz - z;
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ax = dx == 0 ? 9e9 : Math.abs(1 / dx), ay = dy == 0 ? 9e9 : Math.abs(1 / dy), az = dz == 0 ? 9e9 : Math.abs(1 / dz);
        double nx = ax * (dx > 0 ? bx + 1 - x : x - bx), ny = ay * (dy > 0 ? by + 1 - y : y - by), nz = az * (dz > 0 ? bz + 1 - z : z - bz);
        for (int left = Math.abs(ex - bx) + Math.abs(ey - by) + Math.abs(ez - bz); left > 0; left--) {
            if (nx < ny && nx < nz) { bx += sx; nx += ax; }
            else if (ny < nz) { by += sy; ny += ay; }
            else { bz += sz; nz += az; }
            if (blocks.solid(bx, by, bz)) return false;
        }
        return true;
    }

    private static int floor(double v) { int i = (int) v; return v < i ? i - 1 : i; }
}

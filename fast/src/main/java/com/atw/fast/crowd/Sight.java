package com.atw.fast.crowd;

/** Whether somebody is wholly behind solid blocks. Rays from the eye to a grid of points on them; the first one that gets through ends it. */
public final class Sight {
    public interface Blocks {
        /** A full block nobody can look through or past. Unknown ground is not. */
        boolean solid(int x, int y, int z);
    }

    /** Between the rays that meet the body itself, and between those that meet the space it may move into. */
    private static final double FINE = 0.22, WIDE = 0.6;

    private Sight() {}

    /** The one stands at x y z, is high and wide in blocks, and may have moved by margin until this is asked again. */
    public static boolean hidden(Blocks blocks, double ex, double ey, double ez, double x, double y, double z, double high, double wide, double margin) {
        double dx = x - ex, dz = z - ez, far = Math.sqrt(dx * dx + dz * dz), half = wide / 2 + margin;
        if (far < half + 1) return false;
        double sx = -dz / far, sz = dx / far;
        // Across the line of sight, through their middle: the side turned to the eye can lie inside a wall.
        double top = y + high;
        for (int i = 0; i < 5; i++) for (int side = i == 0 ? 1 : -1; side < 2; side += 2) {
            // Three on the body, two on the way to where they may go.
            boolean on = i < 3;
            double a = on ? i * FINE : half - (4 - i) * (half - 2 * FINE) / 2;
            for (double h = top + margin; h >= y - margin; h -= on && h <= top + FINE && h > y ? FINE + 0.03 : WIDE)
                if (open(blocks, ex, ey, ez, x + sx * a * side, h, z + sz * a * side)) return false;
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

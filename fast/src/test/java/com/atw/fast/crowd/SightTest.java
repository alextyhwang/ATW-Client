package com.atw.fast.crowd;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SightTest {
    private static boolean hidden(Sight.Blocks wall, double x, double z) { return Sight.hidden(wall, .5, 65.6, .5, x, 64, z, 1.8, .6, .5); }

    @Test void behindAWall() {
        Sight.Blocks wall = (x, y, z) -> z == 5 && Math.abs(x) < 9 && y >= 63 && y < 70;
        assertTrue(hidden(wall, .5, 10.5));
        assertFalse(hidden(wall, .5, 3.5));
        assertFalse(hidden(wall, 25, 10.5), "past its end");
        // Half out at the end of the wall, and about to step out.
        assertFalse(hidden(wall, 17.4, 10.5));
        assertFalse(hidden((x, y, z) -> false, .5, 10.5));
        assertFalse(hidden((x, y, z) -> z == 5 && y < 65, .5, 10.5), "head over a low wall");
    }

    @Test void throughAHoleOfOneBlock() {
        for (int hx = -1; hx <= 1; hx++) for (int hy = 64; hy <= 65; hy++) {
            int ox = hx, oy = hy;
            Sight.Blocks wall = (x, y, z) -> z == 9 && !(x == ox && y == oy);
            assertFalse(hidden(wall, .5, 11.5), hx + " " + hy);
        }
    }

    @Test void raysAsWalkedInSmallSteps() {
        java.util.Random random = new java.util.Random(3);
        for (int run = 0; run < 2000; run++) {
            long seed = random.nextLong();
            Sight.Blocks some = (x, y, z) -> new java.util.Random(seed + x * 31L + y * 1009L + z * 100003L).nextInt(6) == 0;
            double[] a = new double[3], b = new double[3];
            for (int i = 0; i < 3; i++) { a[i] = random.nextDouble() * 12 - 6; b[i] = random.nextDouble() * 12 - 6; }
            boolean open = true;
            int lx = (int) Math.floor(a[0]), ly = (int) Math.floor(a[1]), lz = (int) Math.floor(a[2]);
            for (int s = 0; s <= 20000; s++) {
                double t = s / 20000.0;
                int x = (int) Math.floor(a[0] + (b[0] - a[0]) * t), y = (int) Math.floor(a[1] + (b[1] - a[1]) * t), z = (int) Math.floor(a[2] + (b[2] - a[2]) * t);
                if (x == lx && y == ly && z == lz) continue;
                lx = x; ly = y; lz = z;
                if (some.solid(x, y, z)) open = false;
            }
            boolean ours = Sight.open(some, a[0], a[1], a[2], b[0], b[1], b[2]);
            // Small steps can jump over a corner, so they may find less than there is, never more.
            if (ours) assertTrue(open, "run " + run);
        }
    }
}

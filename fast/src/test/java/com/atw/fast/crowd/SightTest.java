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
        // One sees past the wall from 18.4 on.
        assertTrue(hidden(wall, 17.4, 10.5));
        assertFalse(hidden(wall, 17.95, 10.5), "about to step out");
        assertFalse(hidden((x, y, z) -> false, .5, 10.5));
        assertFalse(hidden((x, y, z) -> z == 5 && y < 65, .5, 10.5), "head over a low wall");
    }

    /** Whoever can be seen through a hole of one block does not count as hidden, whatever the angle. A strip of less than a twentieth may be missed. */
    @Test void throughAHoleOfOneBlock() {
        java.util.Random random = new java.util.Random(8);
        int seen = 0;
        for (int run = 0; run < 4000; run++) {
            int at = 3 + random.nextInt(12), hx = random.nextInt(9) - 4, hy = 62 + random.nextInt(6), thick = 1 + random.nextInt(2);
            Sight.Blocks wall = (x, y, z) -> z >= at && z < at + thick && !(x == hx && y == hy);
            double x = random.nextDouble() * 16 - 8, z = at + thick + 0.5 + random.nextDouble() * 6;
            int view = 0;
            for (int i = 0; i <= 12; i++) for (int k = 0; k <= 36; k++) if (Sight.open(wall, .5, 65.6, .5, x - .3 + i * .05, 64 + k * .05, z)) view++;
            if (view < 24) continue;
            seen++;
            assertFalse(Sight.hidden(wall, .5, 65.6, .5, x, 64, z, 2, .8, .6), "run " + run + ": hole " + hx + " " + hy + " " + at + ", body " + x + " " + z);
        }
        assertTrue(seen > 40, "seen " + seen);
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

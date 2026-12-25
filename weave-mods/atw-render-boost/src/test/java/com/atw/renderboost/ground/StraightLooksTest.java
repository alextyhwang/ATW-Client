package com.atw.renderboost.ground;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class StraightLooksTest {
    private static final int REACH = 6;

    private static StraightLooks looks() throws Exception {
        Constructor<StraightLooks> made = StraightLooks.class.getDeclaredConstructor();
        made.setAccessible(true);
        return made.newInstance();
    }

    private static StraightLooks.Question question(double x, double y, double z) {
        StraightLooks.Question one = new StraightLooks.Question();
        one.reach = REACH;
        one.x = x;
        one.y = y;
        one.z = z;
        one.centerX = (int) Math.floor(x / 16);
        one.centerY = (int) Math.floor(y / 16);
        one.centerZ = (int) Math.floor(z / 16);
        one.ways = new long[one.wide() * one.wide() * 16];
        Arrays.fill(one.ways, StraightLooks.ANY);
        return one;
    }

    /** Which faces are open to each other, both ways round. */
    private static long ways(Random random, double open) {
        long bits = 0;
        for (int a = 0; a < 6; a++) for (int b = a + 1; b < 6; b++) if (random.nextDouble() < open) bits |= 1L << a * 6 + b | 1L << b * 6 + a;
        return bits;
    }

    @Test void inTheOpenEverythingIsSeen() throws Exception {
        StraightLooks.Question one = question(3, 70, -40);
        StraightLooks.Answer all = looks().find(one);
        for (int dx = -REACH; dx <= REACH; dx++) for (int dz = -REACH; dz <= REACH; dz++) for (int y = 0; y < 16; y++) assertTrue(all.sees(one.centerX + dx, y, one.centerZ + dz));
    }

    /**
     * Looks from anywhere the camera may be until the next answer, in any direction, followed from piece to piece for as long as openings let them through: each
     * piece they come to has to be in the answer.
     */
    @Test void whatALookReachesIsNeverLeftOut() throws Exception {
        Random random = new Random(5);
        StraightLooks looks = looks();
        long reached = 0, left = 0;
        for (int world = 0; world < 60; world++) {
            // Often close to the edge of a piece, where the camera is in another one before the next answer.
            double x = 16 * random.nextInt(40) - 320 + (world % 3 == 0 ? random.nextDouble() * 2 - 1 : random.nextDouble() * 16), y = 16 + random.nextDouble() * 220, z = random.nextDouble() * 600 - 300;
            StraightLooks.Question one = question(x, y, z);
            double open = 0.15 + 0.5 * random.nextDouble();
            for (int i = 0; i < one.ways.length; i++) one.ways[i] = ways(random, open);
            if (world % 4 == 0) one.top = random.nextInt(16);
            StraightLooks.Answer answer = looks.find(one);
            for (int dx = -REACH; dx <= REACH; dx++) for (int dz = -REACH; dz <= REACH; dz++) for (int level = 0; level < 16; level++) if (!answer.sees(one.centerX + dx, level, one.centerZ + dz)) left++;
            for (int look = 0; look < 4000; look++) {
                double[] at = {x + swing(random), y + swing(random), z + swing(random)}, way = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
                int[] piece = {(int) Math.floor(at[0] / 16), (int) Math.floor(at[1] / 16), (int) Math.floor(at[2] / 16)};
                for (int in = -1; ; ) {
                    assertTrue(answer.sees(piece[0], piece[1], piece[2]), "world " + world + " look " + look);
                    reached++;
                    int axis = 0;
                    double soonest = Double.MAX_VALUE;
                    for (int i = 0; i < 3; i++) {
                        double wall = (piece[i] + (way[i] > 0 ? 1 : 0)) * 16, time = way[i] == 0 ? Double.MAX_VALUE : (wall - at[i]) / way[i];
                        if (time < soonest) { soonest = time; axis = i; }
                    }
                    int face = (axis == 0 ? 4 : axis == 1 ? 0 : 2) + (way[axis] > 0 ? 1 : 0);
                    if (in >= 0 && (one.ways[one.place(piece[0] - one.centerX, piece[1], piece[2] - one.centerZ)] >> in * 6 + face & 1) == 0) break;
                    piece[axis] += way[axis] > 0 ? 1 : -1;
                    in = face ^ 1;
                    if (piece[1] < 0 || piece[1] > Math.max(one.top, (int) Math.floor((y - 2) / 16)) || Math.abs(piece[0] - one.centerX) > REACH || Math.abs(piece[2] - one.centerZ) > REACH) break;
                }
            }
        }
        assertTrue(reached > 300_000, "looks " + reached);
        assertTrue(left > 100_000, "leaves something out: " + left);
    }

    /** As far as the camera moves before the next answer, with the sway of a walk, and a plant that stands out of its piece. */
    private static double swing(Random random) { return (random.nextDouble() * 2 - 1) * (StraightLooks.FREE + 0.9); }

    @Test void theAnswerHoldsForABlockAndForItsWorld() throws Exception {
        StraightLooks.Answer one = looks().find(question(100, 70, 100));
        assertEquals(0.9, one.far(100.5, 69.1, 100.2), 1e-6);
        assertTrue(one.sees(500, 3, 500), "beyond what was asked for nothing is left out");
    }
}

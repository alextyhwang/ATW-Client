package com.atw.renderboost.ground;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class GroundSidesTest {
    /** Four corners around a block's side, counterclockwise as seen from outside. Color says which quad it is. */
    private static void quad(int[] to, int number, int side, float x, float y, float z) {
        float[][] c;
        switch (side) {
            case GroundSides.UP: c = new float[][]{{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}}; break;
            case GroundSides.DOWN: c = new float[][]{{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}}; break;
            case GroundSides.NORTH: c = new float[][]{{1, 1, 0}, {1, 0, 0}, {0, 0, 0}, {0, 1, 0}}; break;
            case GroundSides.SOUTH: c = new float[][]{{0, 1, 1}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}}; break;
            case GroundSides.WEST: c = new float[][]{{0, 1, 0}, {0, 0, 0}, {0, 0, 1}, {0, 1, 1}}; break;
            case GroundSides.EAST: c = new float[][]{{1, 1, 1}, {1, 0, 1}, {1, 0, 0}, {1, 1, 0}}; break;
            default: c = new float[][]{{0, 1, 0}, {0, 0, 0}, {1, 0, 1}, {1, 1, 1}};
        }
        for (int i = 0; i < 4; i++) {
            int at = (number * 4 + i) * GroundSides.CORNER;
            to[at] = Float.floatToRawIntBits(c[i][0] + x);
            to[at + 1] = Float.floatToRawIntBits(c[i][1] + y);
            to[at + 2] = Float.floatToRawIntBits(c[i][2] + z);
            to[at + 3] = number;
        }
    }

    private static boolean looksAt(int side, float[] place, float x, float y, float z) {
        switch (side) {
            case GroundSides.UP: return y > place[1] + 1;
            case GroundSides.DOWN: return y < place[1];
            case GroundSides.NORTH: return z < place[2];
            case GroundSides.SOUTH: return z > place[2] + 1;
            case GroundSides.WEST: return x < place[0];
            case GroundSides.EAST: return x > place[0] + 1;
            default: return true;
        }
    }

    @Test void nothingSeenIsLeftOutAndTheOrderStays() {
        Random random = new Random(3);
        int quads = 500;
        int[] in = new int[quads * GroundSides.QUAD], out = new int[in.length], where = new int[quads], side = new int[quads];
        float[][] place = new float[quads][];
        for (int i = 0; i < quads; i++) {
            side[i] = random.nextInt(7);
            place[i] = new float[]{random.nextInt(16) + 32, random.nextInt(16) + 64, random.nextInt(16) + 240};
            quad(in, i, side[i], place[i][0], place[i][1], place[i][2]);
            // Every third one has a picture with holes, the third of four beside each other.
            float u = i % 3 == 0 ? 0.5F : 0.25F;
            for (int corner = 0; corner < 4; corner++) {
                in[i * GroundSides.QUAD + corner * GroundSides.CORNER + 4] = Float.floatToRawIntBits(u + (corner & 1) * 0.25F);
                in[i * GroundSides.QUAD + corner * GroundSides.CORNER + 5] = Float.floatToRawIntBits((corner >> 1) * 0.25F);
            }
            if (i % 3 == 0) side[i] += GroundSides.WAYS;
        }
        Holes holes = new Holes(64, 64);
        holes.note(16, 0, 16, 16);
        GroundSides sides = new GroundSides();
        sides.sort(in, out, where, quads, holes, false);
        assertEquals(quads * 4, sides.from[GroundSides.ALL]);
        boolean[] there = new boolean[quads];
        for (int s = 0; s < GroundSides.ALL; s++) for (int corner = sides.from[s], last = -1; corner < sides.from[s + 1]; corner += 4) {
            int number = out[corner * GroundSides.CORNER + 3];
            assertEquals(s, side[number]);
            assertTrue(number > last, "order within a side");
            last = number;
            there[number] = true;
        }
        for (boolean one : there) assertTrue(one);
        int left = 0;
        for (int look = 0; look < 3000; look++) {
            float x = random.nextFloat() * 60 + 10, y = random.nextFloat() * 60 + 40, z = random.nextFloat() * 60 + 215;
            int seen = sides.seen(x, y, z, 0) | sides.seen(x, y, z, GroundSides.WAYS) << GroundSides.WAYS;
            left += GroundSides.ALL - Integer.bitCount(seen);
            for (int i = 0; i < quads; i++) if (looksAt(side[i] % GroundSides.WAYS, place[i], x, y, z)) assertTrue((seen >> side[i] & 1) != 0);
        }
        assertTrue(left > 3000, "leaves something out");
    }

    @Test void twistedAndEmptyQuadsAreAlwaysDrawn() {
        int[] in = new int[2 * GroundSides.QUAD], out = new int[in.length];
        quad(in, 0, GroundSides.UP, 0, 0, 0);
        // Two corners changed places: one half looks up, one down.
        for (int i = 0; i < 3; i++) { int a = GroundSides.CORNER + i, b = 2 * GroundSides.CORNER + i, keep = in[a]; in[a] = in[b]; in[b] = keep; }
        GroundSides sides = new GroundSides();
        sides.sort(in, out, new int[2], 2, null, false);
        assertEquals(8, sides.from[GroundSides.OTHER + 1] - sides.from[GroundSides.OTHER]);
    }
}

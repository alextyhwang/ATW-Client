package com.atw.fast.crowd;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BoxesTest {
    /** What ModelBox writes for a box, written down here once more by hand for an arm of 4 by 12 by 4 at 40, 16. */
    @Test void aBoxLiesInItsTextureAsMinecraftSays() {
        Shape arm = new Shape(-3, -2, -2, 1, 10, 2, false, 40, 16, 4, 12, 4), other = new Shape(-3, -2, -2, 1, 10, 2, true, 40, 16, 4, 12, 4);
        assertTrue(arm.has(-3, -2, 2, 40, 20) && arm.has(-3, -2, -2, 44, 20) && arm.has(1, 10, 2, 52, 32));
        assertTrue(arm.has(1, -2, -2, 48, 20) && arm.has(-3, 10, -2, 48, 20) && arm.has(1, 10, 2, 52, 16));
        assertFalse(arm.has(1, -2, -2, 44, 20) || arm.has(-3, -2, -2, 48, 20));
        assertTrue(other.has(1, -2, -2, 44, 20) && other.has(-3, -2, -2, 48, 20));
    }

    /** Against the plain way: turn by x, then y, then z, move, turn the whole body. */
    @Test void partsHangWhereTheModelPutsThem() {
        Random random = new Random(5);
        float[] stand = new float[12], part = new float[24];
        for (int run = 0; run < 500; run++) {
            double[] v = {random.nextDouble() - .5, random.nextDouble() - .5, random.nextDouble() - .5}, p = v.clone();
            float ax = run % 4 == 0 ? 0 : random.nextFloat() * 6 - 3, ay = run % 3 == 0 ? 0 : random.nextFloat() * 6 - 3, az = run % 5 == 0 ? 0 : random.nextFloat() * 6 - 3, yaw = random.nextFloat() * 720 - 360;
            Pose.stand(stand, 3, 4, 5, yaw, 0.9375F, 1.5F);
            Pose.part(stand, part, 12, .1F, .2F, .3F, ax, ay, az);
            p = new double[]{p[0], p[1] * Math.cos(ax) - p[2] * Math.sin(ax), p[1] * Math.sin(ax) + p[2] * Math.cos(ax)};
            p = new double[]{p[0] * Math.cos(ay) + p[2] * Math.sin(ay), p[1], -p[0] * Math.sin(ay) + p[2] * Math.cos(ay)};
            p = new double[]{p[0] * Math.cos(az) - p[1] * Math.sin(az), p[0] * Math.sin(az) + p[1] * Math.cos(az), p[2]};
            p = new double[]{-(p[0] + .1) * .9375, -(p[1] + .2 - 1.5) * .9375, (p[2] + .3) * .9375};
            double t = Math.toRadians(180 - yaw);
            p = new double[]{p[0] * Math.cos(t) + p[2] * Math.sin(t) + 3, p[1] + 4, -p[0] * Math.sin(t) + p[2] * Math.cos(t) + 5};
            for (int row = 0; row < 3; row++)
                assertEquals(p[row], part[12 + row * 4] * v[0] + part[13 + row * 4] * v[1] + part[14 + row * 4] * v[2] + part[15 + row * 4], 2e-5, "run " + run + " row " + row);
        }
    }

    @Test void aRecordIsWhereTheShaderReadsIt() {
        Boxes boxes = new Boxes(1);
        float[] m = new float[12];
        Pose.stand(m, 1, 2, 3, 180, 1, 0);
        for (int i = 0; i < 3; i++) boxes.add(new Shape(0, 0, 0, 1, 2, 3, false, 5, 6, 7, 8, 9), m, 0, 11 | 12 << 16, 256 | 512 << 16, 0x04030201, Boxes.state(240, 16, 1, Boxes.SOLID), 0x08070605, 2);
        ByteBuffer b = boxes.bytes();
        assertEquals(3 * Boxes.STRIDE, b.remaining());
        int at = b.position() + 2 * Boxes.STRIDE;
        assertEquals(Crowds.HEADER, b.position());
        assertArrayEquals(new float[]{1, 2, 3}, new float[]{b.getFloat(at + 12), b.getFloat(at + 28), b.getFloat(at + 44)});
        assertArrayEquals(new int[]{11, 12, 5, 6, 256, 512}, new int[]{b.getShort(at + 48), b.getShort(at + 50), b.getShort(at + 52), b.getShort(at + 54), b.getShort(at + 60), b.getShort(at + 62)});
        assertArrayEquals(new int[]{7, 8, 9, 2, 1, 240, 16, 255, 2, 5}, new int[]{b.get(at + 56), b.get(at + 57), b.get(at + 58), b.get(at + 59), b.get(at + 64), b.get(at + 68) & 255, b.get(at + 69), b.get(at + 70) & 255, b.get(at + 71), b.get(at + 72)});
    }

    @Test void texturesNeverShareAPlace() {
        Atlas atlas = new Atlas(256);
        Random random = new Random(1);
        boolean[][] used = new boolean[256][256];
        Atlas.Slot s;
        for (int id = 1; (s = atlas.add(id, 64, random.nextBoolean() ? 32 : 64)) != null; id++) {
            assertSame(s, atlas.find(id));
            for (int y = s.y; y < s.y + s.height; y++) for (int x = s.x; x < s.x + s.width; x++) { assertFalse(used[y][x]); used[y][x] = true; }
        }
        assertTrue(atlas.count() >= 16);
    }

    @Test void thingsLieInHandsAndEqualOnesAreOneModel() {
        Things things = new Things();
        byte[] sword = new byte[4 * Things.CORNER], bow = new byte[8 * Things.CORNER];
        bow[3] = 1;
        assertEquals(0, things.model(sword, 0, 0));
        assertEquals(1, things.model(bow, 0, 0));
        assertEquals(1, things.model(bow.clone(), 0, 0));
        assertArrayEquals(new int[]{4, 8, 2}, new int[]{things.first(1), things.corners(1), things.revision()});
        float[] m = {0, 1, 0, 5, 1, 0, 0, 6, 0, 0, 1, 7}, local = {2, 0, 0, 1, 0, 2, 0, 2, 0, 0, 2, 3};
        for (int i = 0; i < 9; i++) things.add(1, m, 0, local, i);
        things.add(0, m, 0, local, 77);
        ByteBuffer b = things.records();
        assertEquals(10 * Things.STRIDE, b.remaining());
        // The sword comes first, whoever was added first: x and y are swapped by m.
        assertArrayEquals(new float[]{0, 2, 0, 7, 2, 0, 0, 7, 0, 0, 2, 10}, floats(b, 0));
        assertEquals(77, b.getInt(48));
        assertEquals(8, b.getInt(9 * Things.STRIDE + 48));
        things.begin();
        assertEquals(0, things.count() + things.many(1));
    }

    private static float[] floats(ByteBuffer b, int at) {
        float[] f = new float[12];
        for (int i = 0; i < 12; i++) f[i] = b.getFloat(at + i * 4);
        return f;
    }

    /** The same thing with and without a shine are two. */
    @Test
    void whatShinesIsAModelOfItsOwn() {
        Things things = new Things();
        byte[] bow = new byte[Things.CORNER * 4];
        assertEquals(0, things.model(bow, 0, 0));
        assertEquals(1, things.model(bow, 7, 1));
        assertEquals(7, things.shine(1));
    }

    @Test
    void matricesFollowOneAnother() {
        float[] all = new float[Pose.SIZE * 3], point = {0.3F, -0.7F, 1.1F}, once = new float[3], twice = new float[3];
        Pose.stand(all, 1, 2, 3, 40, 0.9F, 1.5F);
        float[] b = new float[Pose.SIZE];
        Pose.stand(b, -2, 0.5, 4, -70, 1.2F, 0.1F);
        Pose.times(all, Pose.SIZE, all, 0, b, 0);
        for (int r = 0; r < 3; r++) once[r] = b[r * 4] * point[0] + b[r * 4 + 1] * point[1] + b[r * 4 + 2] * point[2] + b[r * 4 + 3];
        for (int r = 0; r < 3; r++) twice[r] = all[r * 4] * once[0] + all[r * 4 + 1] * once[1] + all[r * 4 + 2] * once[2] + all[r * 4 + 3];
        for (int r = 0, i = Pose.SIZE; r < 3; r++, i += 4) assertEquals(twice[r], all[i] * point[0] + all[i + 1] * point[1] + all[i + 2] * point[2] + all[i + 3], 1e-4);
    }
}

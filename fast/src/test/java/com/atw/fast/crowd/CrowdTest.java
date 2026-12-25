package com.atw.fast.crowd;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CrowdTest {
    private static final Letters.Font FONT = new Letters.Font() {
        @Override public float advance(int letter) { return 6; }
        @Override public int columns(char sign) { return sign == '\u4e00' ? 0x0F : 0; }
        @Override public boolean pagesOnly() { return false; }
        @Override public float bold() { return 1; }
        @Override public int code(int number) { return number * 0x010203; }
    };

    @Test void aLineOfText() {
        Quads q = new Quads();
        assertEquals(256, Letters.PLAIN.length());
        assertTrue(Letters.lay(q, FONT, "a \u00a7c\u00a7lb\u00a7r\u4e00", 10, 0, 0x123456, false));
        // a, b twice because it is bold, one sign from a page.
        assertEquals(4, q.count());
        assertEquals(10, q.corners[0]);
        assertEquals(22, q.corners[Quads.FLOATS]);
        assertEquals(23, q.corners[2 * Quads.FLOATS]);
        assertEquals(22 + 7, q.corners[3 * Quads.FLOATS]);
        assertEquals(0x4e, q.page(3));
        assertEquals(0xFF563412, q.rgba[0]);
        assertEquals(q.rgba[0], q.rgba[3]);
        assertEquals(0xFF000000 | Letters.swap(12 * 0x010203), q.rgba[1]);
        assertFalse(Letters.lay(q, FONT, "x\u00a7ky", 0, 0, 0, false));
        assertEquals(4, q.count());
    }

    @Test void onlyTheChangedLabelIsSentAgain() {
        LabelBank bank = new LabelBank();
        Quads a = new Quads(), b = new Quads();
        Letters.lay(a, FONT, "first name", 0, 0, 0, false);
        Letters.lay(b, FONT, "second", 0, 0, 0, false);
        int one = bank.put(a, -1, 0), two = bank.put(b, -1, 7);
        assertTrue(bank.changed().remaining() >= (a.count() + b.count()) * LabelBank.QUAD);
        assertNull(bank.changed());
        bank.free(two, b.count());
        assertEquals(two, bank.put(b, -1, 300));
        ByteBuffer part = bank.changed();
        assertEquals(two * LabelBank.QUAD, part.position());
        assertEquals(300, part.order(ByteOrder.nativeOrder()).getInt(part.position() + 20) & 0xFFFF);
        assertEquals(-1, bank.put(b, 3, 0));
        // Many names: the buffer grows and keeps what it had.
        int was = bank.generation();
        for (int i = 0; i < 300; i++) bank.put(a, -1, i);
        assertTrue(bank.generation() > was && bank.quads() * LabelBank.QUAD <= bank.capacity());
        part = bank.changed();
        assertEquals(a.corners[0], part.getFloat(one * LabelBank.QUAD));
        assertEquals(a.rgba[0], part.getInt(one * LabelBank.QUAD + 16));
    }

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
        for (int i = 0; i < 3; i++) boxes.add(new Shape(0, 0, 0, 1, 2, 3, false, 5, 6, 7, 8, 9), m, 0, 11 | 12 << 16, 256 | 512 << 16, 0x04030201, Boxes.state(240, 16, 1, Boxes.SOLID), 0x08070605);
        ByteBuffer b = boxes.bytes();
        assertEquals(3 * Boxes.STRIDE, b.remaining());
        int at = 2 * Boxes.STRIDE;
        assertArrayEquals(new float[]{1, 2, 3}, new float[]{b.getFloat(at + 12), b.getFloat(at + 28), b.getFloat(at + 44)});
        assertArrayEquals(new int[]{11, 12, 5, 6, 256, 512}, new int[]{b.getShort(at + 48), b.getShort(at + 50), b.getShort(at + 52), b.getShort(at + 54), b.getShort(at + 60), b.getShort(at + 62)});
        assertArrayEquals(new int[]{7, 8, 9, 1, 240, 16, 255, 2, 5}, new int[]{b.get(at + 56), b.get(at + 57), b.get(at + 58), b.get(at + 64), b.get(at + 68) & 255, b.get(at + 69), b.get(at + 70) & 255, b.get(at + 71), b.get(at + 72)});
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
}

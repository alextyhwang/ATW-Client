package com.atw.fast.crowd;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class LabelsTest {
    /** Each letter shows the same points of its picture at the same places, only its empty rim is gone. */
    @Test void aTightSquareShowsTheSame() {
        int[] picture = new int[128 * 128];
        int a = Letters.PLAIN.indexOf('a'), left = a % 16 * 8, top = a / 16 * 8;
        picture[(top + 2) * 128 + left + 1] = picture[(top + 6) * 128 + left + 4] = -1;
        final float[][] points = Letters.points(picture, 128, 128);
        assertArrayEquals(new float[]{1, 2, 5, 7}, points[a]);
        Letters.Font tight = new Letters.Font() {
            public float advance(int letter) { return FONT.advance(letter); }
            public int columns(char sign) { return FONT.columns(sign); }
            public boolean pagesOnly() { return false; }
            public float bold() { return FONT.bold(); }
            public int code(int number) { return FONT.code(number); }
            public float[] points(int letter) { return points[letter]; }
        };
        for (String text : new String[]{"a", "\u00a7oa"}) {
            Quads whole = new Quads(), cut = new Quads();
            assertTrue(Letters.lay(whole, FONT, text, 3, 5, -1, false, 0));
            assertTrue(Letters.lay(cut, tight, text + "b", 3, 5, -1, false, 0));
            assertEquals(1, cut.count(), "b has no points");
            for (int c = 0; c < 4; c++) {
                float x = cut.corner(0, c, 0), y = cut.corner(0, c, 1), u = cut.corner(0, c, 2), v = cut.corner(0, c, 3);
                // Where the whole square shows this place of the picture.
                float down = (v - whole.corner(0, 0, 3)) / (whole.corner(0, 1, 3) - whole.corner(0, 0, 3)), over = (u - whole.corner(0, 0, 2)) / (whole.corner(0, 3, 2) - whole.corner(0, 0, 2));
                assertEquals(whole.corner(0, 0, 1) + down * (whole.corner(0, 1, 1) - whole.corner(0, 0, 1)), y, 1e-4);
                assertEquals(whole.corner(0, 0, 0) + down * (whole.corner(0, 1, 0) - whole.corner(0, 0, 0)) + over * (whole.corner(0, 3, 0) - whole.corner(0, 0, 0)), x, 1e-4);
            }
        }
    }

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
        assertTrue(Letters.lay(q, FONT, "a \u00a7c\u00a7lb\u00a7r\u4e00", 10, 0, 0xFF123456, false, 0));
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
        assertFalse(Letters.lay(q, FONT, "x\u00a7ky", 0, 0, 0, false, 0));
        assertEquals(4, q.count());
    }

    @Test void onlyTheChangedLabelIsSentAgain() {
        LabelBank bank = new LabelBank();
        Quads a = new Quads(), b = new Quads();
        Letters.lay(a, FONT, "first name", 0, 0, 0, false, 0);
        Letters.lay(b, FONT, "second", 0, 0, 0, false, 0);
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
}

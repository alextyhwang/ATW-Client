package com.atw.fast.crowd;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class LabelsTest {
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

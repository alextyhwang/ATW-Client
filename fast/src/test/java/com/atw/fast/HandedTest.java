package com.atw.fast;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.ToIntBiFunction;

import static org.junit.jupiter.api.Assertions.*;

/** The other side is C++ (src/mac/atwgl/gl.mm) and reads these bytes by their place. */
class HandedTest {
    @Test
    void theListIsWhatTheLibraryReads() {
        Handed h = new Handed();
        h.begin();
        ByteBuffer some = ByteBuffer.allocateDirect(20).order(ByteOrder.nativeOrder());
        some.putInt(0, 7).position(0);
        assertEquals(0, h.put(some));
        int parameters = h.parameters(1, 2, 3);
        assertEquals(256, parameters);
        h.clearStencil();
        h.draw(5, Handed.QUADS, 24, 48, 9).records(0, 0).buffer(1, 33, 64).with(parameters).texture(0, 11).hard(1, 12);
        ByteBuffer list = h.list();
        assertArrayEquals(new int[]{1, 2, 512, 0}, ints(list, 0, 4));
        assertEquals(0, list.getInt(16));
        assertArrayEquals(new int[]{5, 4, 24, 48, 9, -1, 0, 256, 0, 0, 33, 64, -1, 0, -1, 0, 11, 12, 0, 0, 2, 0, 0, 0}, ints(list, 112, 24));
        assertEquals(7, h.records().getInt(0));
        assertEquals(3F, h.records().getFloat(264));
    }

    @Test
    void whatIsThereStaysWhenItGrows() {
        Handed h = new Handed();
        h.begin();
        h.parameters(4);
        h.room(1 << 20, 16);
        assertEquals(4F, h.records().getFloat(0));
        for (int i = 0; i < 100; i++) h.draw(i + 1, 0, i, 0, 1);
        for (int i = 0; i < 100; i++) assertEquals(i + 1, h.list().getInt(Handed.HEAD + i * Handed.ENTRY));
    }

    @Test
    void withoutTheLibraryOpenGlDraws() {
        Handed h = new Handed();
        assertEquals(0, Handed.make("", "a", "b", new int[Handed.STATE]));
        h.begin();
        assertTrue(h.send());
        h.draw(1, 0, 3, 0, 1);
        assertFalse(h.send());
        System.getProperties().put("atw.gl.hand", (ToIntBiFunction<ByteBuffer, ByteBuffer>) (list, records) -> list.getInt(4));
        try { assertTrue(h.send()); } finally { System.getProperties().remove("atw.gl.hand"); }
    }

    private static int[] ints(ByteBuffer from, int at, int many) {
        int[] out = new int[many];
        for (int i = 0; i < many; i++) out[i] = from.getInt(at + i * 4);
        return out;
    }
}

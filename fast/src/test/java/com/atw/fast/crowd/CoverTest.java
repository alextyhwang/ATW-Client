package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class CoverTest {
    /** A head as in a skin: 8 by 8 by 8 at 0 0 of 64 by 64. */
    private static final Shape HEAD = new Shape(0, 0, 0, 1, 1, 1, false, 0, 0, 8, 8, 8);

    private static int[] skin(int argb) { int[] p = new int[64 * 64]; Arrays.fill(p, argb); return p; }

    @Test
    void oneHoleOpensTheBoxAndOnePointFillsIt() {
        int[] solid = skin(0xFF102030), empty = skin(0x19FFFFFF);
        assertTrue(new Cover(solid, 64, 64).solid(HEAD, 64, 64));
        assertTrue(new Cover(empty, 64, 64).empty(HEAD, 64, 64));
        assertFalse(new Cover(empty, 64, 64).solid(HEAD, 64, 64));
        // The front lies at 8 8 to 16 16.
        solid[15 * 64 + 15] = 0xFE000000;
        empty[15 * 64 + 15] = 0x1A000000;
        assertFalse(new Cover(solid, 64, 64).solid(HEAD, 64, 64));
        assertFalse(new Cover(empty, 64, 64).empty(HEAD, 64, 64));
    }

    @Test
    void whatNoSideShowsDoesNotCount() {
        int[] solid = skin(-1);
        // Left of the top, and right of the back.
        solid[0] = solid[7 * 64 + 7] = solid[7 * 64 + 24] = solid[8 * 64 + 32] = 0;
        assertTrue(new Cover(solid, 64, 64).solid(HEAD, 64, 64));
        solid[7 * 64 + 8] = 0;
        assertFalse(new Cover(solid, 64, 64).solid(HEAD, 64, 64));
    }

    @Test
    void aFinerTextureCoversTheSamePlaces() {
        int[] fine = new int[128 * 128];
        Arrays.fill(fine, -1);
        fine[15 * 128 + 15] = 0;
        assertTrue(new Cover(fine, 128, 128).solid(HEAD, 64, 64));
        fine[16 * 128 + 31] = 0;
        assertFalse(new Cover(fine, 128, 128).solid(HEAD, 64, 64));
        assertFalse(new Cover(new int[16], 4, 4).solid(new Shape(0, 0, 0, 1, 1, 1, false, 3, 0, 1, 1, 1), 4, 4));
    }
}

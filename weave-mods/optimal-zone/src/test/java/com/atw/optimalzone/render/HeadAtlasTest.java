package com.atw.optimalzone.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HeadAtlasTest {
    @Test void everyFaceAndHatHasPrivateTexelsAndLeavesTheWhiteSampleFree() {
        boolean[] occupied = new boolean[HeadAtlas.WIDTH * HeadAtlas.HEIGHT];
        for (int slot = 0; slot < HeadAtlas.LIMIT; slot++) {
            int x = HeadAtlas.x(slot), y = HeadAtlas.y(slot);
            assertTrue(x >= 0 && x + 16 <= HeadAtlas.WIDTH);
            assertTrue(y >= 0 && y + 8 <= HeadAtlas.HEIGHT);
            for (int row = y; row < y + 8; row++) {
                for (int col = x; col < x + 16; col++) {
                    int index = row * HeadAtlas.WIDTH + col;
                    assertFalse(occupied[index]);
                    occupied[index] = true;
                }
            }
        }
        assertFalse(occupied[occupied.length - 1]);
    }

    @Test void directPathNeedsNoGlContextForSmallAndOversizedLists() {
        HeadAtlas atlas = new HeadAtlas();
        assertFalse(atlas.prepare(0));
        assertFalse(atlas.prepare(7));
        assertFalse(atlas.prepare(HeadAtlas.LIMIT + 1));
        assertTrue(atlas.ensure(0, -1));
    }
}

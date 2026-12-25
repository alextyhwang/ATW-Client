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

    @Test void aFaceKeepsItsPlaceWhileOthersComeAndGo() throws Exception {
        HeadAtlas atlas = new HeadAtlas();
        Object[] owners = field(atlas, "owners");
        int[] sources = field(atlas, "sources");
        Object skin = new Object(), other = new Object();
        sources[5] = 40; owners[5] = skin;
        assertEquals(5, atlas.slot(40, skin, -1));
        assertEquals(5, atlas.slot(40, skin, 5));
        assertEquals(5, atlas.slot(40, skin, 9), "an old place of somebody else");
        // Nothing may be copied before begin(), so whoever is not there is drawn from the skin itself.
        assertEquals(-1, atlas.slot(40, other, 5), "the number of a deleted texture, given out again");
        assertEquals(-1, atlas.slot(41, skin, -1));
    }

    @SuppressWarnings("unchecked") private static <T> T field(Object of, String name) throws Exception {
        var field = of.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(of);
    }
}

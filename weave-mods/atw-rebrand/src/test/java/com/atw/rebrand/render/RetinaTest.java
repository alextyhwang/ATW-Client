package com.atw.rebrand.render;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RetinaTest {
    /** Minecraft's own rule, in whatever the window counts. */
    private static int minecraft(int width, int height, int wanted, boolean even) {
        int size = 1, most = wanted == 0 ? 1000 : wanted;
        while (size < most && width / (size + 1) >= 320 && height / (size + 1) >= 240) size++;
        return even && size % 2 != 0 && size != 1 ? size - 1 : size;
    }

    @Test void menusAndHudKeepTheirSizeAndPlace() {
        int[][] windows = {{1200, 780}, {1200, 675}, {854, 480}, {1512, 982}, {1800, 1169}, {300, 200}, {1201, 777}};
        for (int[] window : windows) for (int wanted = 0; wanted <= 5; wanted++) for (boolean even : new boolean[]{false, true}) {
            int points = minecraft(window[0], window[1], wanted, even), pixels = Retina.gui(window[0] * 2, window[1] * 2, wanted, even, 2);
            assertEquals(points * 2, pixels, window[0] + "x" + window[1] + " " + wanted + " " + even);
            // Lunar's own copy of the rule gets ours as the wish.
            if (window[0] >= 320 && window[1] >= 240) assertEquals(pixels, minecraft(window[0] * 2, window[1] * 2, pixels, even));
            assertEquals((int) Math.ceil(window[0] / (double) points), (int) Math.ceil(window[0] * 2 / (double) pixels));
        }
    }

    @Test void anOrdinaryScreenIsLeftToMinecraft() { assertEquals(0, Retina.gui(1920, 1080, 0, false, 1)); }

    @Test void onlyTheMacAndOnlyUntilSomebodySaysNo() {
        assertTrue(Retina.on(null, "Mac OS X", 1));
        assertFalse(Retina.on("false", "Mac OS X", 1));
        assertFalse(Retina.on(null, "Windows 11", 1));
        assertFalse(Retina.on(null, "Linux", 1));
        assertTrue(Retina.on(null, "Linux", 2));
    }

    @Test void aNewScaleIsANewSizeOnce() throws Exception {
        Retina.resized(false);
        Retina.screen(2);
        assertTrue(Retina.resized(false));
        assertFalse(Retina.resized(false));
        assertTrue(Retina.resized(true));
        assertEquals(1200, Retina.pixels(1200), "macOS did not give the window its pixels");
        java.lang.reflect.Field sharp = Retina.class.getDeclaredField("sharp");
        sharp.setAccessible(true);
        sharp.set(null, true);
        assertEquals(2400, Retina.pixels(1200));
        assertEquals(600, Retina.point(1200));
        Retina.screen(1);
        assertEquals(1200, Retina.pixels(1200));
        sharp.set(null, false);
    }
}

package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class GuiScaleTest {
    private static final List<Integer> MACBOOK = GuiScale.sizes(3024, 1890, false), SMALL = GuiScale.sizes(1280, 720, false);

    @Test void onlySizesThatFitTheWindowAreOffered() {
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7), MACBOOK);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8), GuiScale.sizes(3024, 1964, false));
        assertEquals(List.of(0, 1, 2, 3), SMALL);
        assertEquals(List.of(0, 1, 2), GuiScale.sizes(854, 480, false));
        assertEquals(List.of(0, 1), GuiScale.sizes(300, 200, false));
        // The thin letters round to even sizes, so an odd one would look like its neighbor.
        assertEquals(List.of(0, 1, 2, 4, 6), GuiScale.sizes(3024, 1890, true));
    }

    @Test void clicksGoRoundInBothDirections() {
        int size = 0;
        for (int wanted : new int[]{1, 2, 3, 0, 1}) assertEquals(wanted, size = GuiScale.next(SMALL, size, 1));
        for (int wanted : new int[]{0, 3, 2, 1, 0}) assertEquals(wanted, size = GuiScale.next(SMALL, size, -1));
    }

    @Test void aSizeFromALargerWindowIsTheLargestHere() {
        assertEquals("3", GuiScale.size(SMALL, 7));
        assertEquals("7", GuiScale.size(MACBOOK, 7));
        assertEquals("Auto", GuiScale.size(SMALL, 0));
        assertEquals(2, GuiScale.next(SMALL, 7, -1));
        assertEquals(0, GuiScale.next(SMALL, 7, 1));
    }

    @Test void resolutionsHaveNames() {
        assertEquals("2560 x 1440, 120 Hz", Screens.name(2560, 1440, 120));
        assertEquals("1512 x 982", Screens.name(1512, 982, 0));
    }
}

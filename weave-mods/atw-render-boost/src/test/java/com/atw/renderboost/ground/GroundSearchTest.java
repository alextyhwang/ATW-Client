package com.atw.renderboost.ground;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class GroundSearchTest {
    /** OptiFine's shift by more than 31: north to east also says yes when a piece is open to below. Only one way round, so both() drops it. */
    @Test void falseOpeningsGoAndTrueOnesStay() {
        long bits = 0;
        int[] open = {0, 1};
        for (int a : open) for (int b : open) bits |= 1L << a * 6 + b;
        long wrong = bits | 1L << 2 * 6 + 5;
        assertEquals(bits, GroundSearch.both(wrong));
        long all = (1L << 36) - 1;
        assertEquals(all, GroundSearch.both(all));
        assertEquals(0, GroundSearch.both(0));
    }
}

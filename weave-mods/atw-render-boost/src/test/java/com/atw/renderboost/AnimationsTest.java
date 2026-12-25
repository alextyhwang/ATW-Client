package com.atw.renderboost;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AnimationsTest {
    /** Some in each frame, all after half a tick, never fewer than before. */
    @Test void aTicksPicturesAreOutAfterHalfOfIt() {
        for (int count : new int[]{1, 7, 40, 300}) for (long frame : new long[]{1_000_000, 4_200_000, 16_700_000, 40_000_000}) {
            int before = 0, most = 0;
            long after = 0;
            while (before < count) {
                int now = Animations.due(count, after);
                assertTrue(now > before || now == before && frame < Animations.TIME / count, count + " " + after);
                most = Math.max(most, now - before);
                before = now;
                after += frame;
            }
            assertTrue(after - frame <= Animations.TIME + frame, "done in time");
            if (frame == 1_000_000) assertTrue(most <= count / 25 + 2, "none has many: " + most + " of " + count);
        }
        assertEquals(0, Animations.due(0, 5));
        assertEquals(1, Animations.due(9, -5), "a clock that went back");
    }
}

package com.atw.optimalzone.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AfterTickTest {
    private final StringBuilder done = new StringBuilder();
    private final AfterTick after = new AfterTick(1, () -> done.append('a'), () -> done.append('b'));

    private String since() {
        String what = done.toString();
        done.setLength(0);
        return what;
    }

    @Test void onePieceAFrameAndNoneInTheTicksOwn() {
        after.begin(true);
        assertEquals("", since());
        after.frame();
        assertEquals("", since());
        after.frame();
        assertEquals("a", since());
        after.frame();
        assertEquals("b", since());
        after.frame();
        assertEquals("", since());
    }

    /** At 300, 60, 20 and 10 frames a second: each piece once for each tick, in its order. */
    @Test void onceForEachTickHoweverFewFramesThereAre() {
        for (int[] rate : new int[][]{{1, 15}, {1, 3}, {1, 1}, {2, 1}}) {
            since();
            for (int i = 0; i < 50; i++) {
                for (int tick = 0; tick < rate[0]; tick++) after.begin(true);
                for (int frame = 0; frame < rate[1]; frame++) after.frame();
            }
            after.rest();
            assertEquals(String.join("", java.util.Collections.nCopies(50 * rate[0], "ab")), since(), rate[0] + " ticks, " + rate[1] + " frames");
        }
    }

    @Test void nowMeansNowAndForgottenIsGone() {
        after.begin(false);
        assertEquals("ab", since());
        after.begin(true);
        after.forget();
        after.frame();
        after.frame();
        after.begin(true);
        assertEquals("", since());
    }

    /** A piece that fails is not tried again and does not hold up the others. */
    @Test void aFailingPieceIsLeftBehind() {
        AfterTick broken = new AfterTick(1, () -> { throw new IllegalStateException(); }, () -> done.append('b'));
        broken.begin(true);
        broken.frame();
        assertThrows(IllegalStateException.class, broken::frame);
        broken.frame();
        assertEquals("b", since());
    }
}

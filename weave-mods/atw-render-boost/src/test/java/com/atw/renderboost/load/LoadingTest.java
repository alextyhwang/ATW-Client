package com.atw.renderboost.load;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LoadingTest {
    private static final long MS = 1_000_000;

    /** As many pieces a second as at 250 FPS, never fewer than OptiFine, and nothing extra while others wait. */
    @Test void whilePlayingThePaceFollowsTheClock() {
        assertEquals(1, Loading.playing(1, 0, 1 * MS));
        assertEquals(1, Loading.playing(1, 0, 5 * MS));
        assertEquals(4, Loading.playing(1, 0, 17 * MS));
        assertEquals(4, Loading.playing(1, 0, 900 * MS));
        assertEquals(1, Loading.playing(1, 1000, 17 * MS));
    }
}

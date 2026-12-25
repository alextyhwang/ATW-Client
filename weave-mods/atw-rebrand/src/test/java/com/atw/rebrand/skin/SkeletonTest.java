package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** When the shapes of what is still loading come and go. */
class SkeletonTest {
    private long now = 1_000_000_000L;
    private final Skeleton soon = new Skeleton(() -> now);

    /** Frame by frame, as a page does it. */
    private void pass(int ms, boolean missing) {
        for (int i = 0; i < ms; i += 10) { now += 10_000_000L; soon.expect(missing); }
    }

    @AfterEach void back() {
        Paint.pretended = null;
        Paint.s = 1;
    }

    @Test void whatIsThereInAMomentHasNoShape() {
        pass(140, true);
        assertFalse(soon.covers());
        pass(200, false);
        assertEquals(0, soon.amount());
    }

    @Test void aShapeStaysAMomentAndThenGoesAwayOverWhatCame() {
        pass(200, true);
        assertTrue(soon.covers() && soon.amount() > 0 && soon.amount() < 1);
        pass(200, false);
        assertTrue(soon.covers());
        assertEquals(1, soon.amount());
        pass(200, false);
        assertFalse(soon.covers());
        assertTrue(soon.amount() > 0 && soon.amount() < 1);
        pass(200, false);
        assertEquals(0, soon.amount());
    }

    @Test void aPageThatWasClosedBeginsAnew() {
        pass(1000, true);
        now += 5_000_000_000L;
        soon.expect(true);
        assertFalse(soon.covers());
    }

    @Test void piecesAreDrawnInEveryWindow() {
        for (float[] window : RowCheck.WINDOWS) {
            Paint.pretended = window;
            Paint.measure();
            assertDoesNotThrow(() -> Skeleton.figure(Room.left, Room.list, 6, -1, 1));
        }
    }
}

package com.atw.renderboost.load;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ArrivalTest {
    private static final long MS = 1_000_000;

    @Test void aSlowLineAndASlowClientReadDifferently() {
        Arrival.Change slow = new Arrival.Change(0);
        for (int i = 0; i < 20; i++) slow.chunk(i, 0, (100 + i * 500) * MS);
        slow.position(50 * MS);
        slow.chunk(3, 0, 9700 * MS);
        assertFalse(slow.frame(5, 2, 9800 * MS));
        assertFalse(slow.frame(9, 0, 9900 * MS));
        assertTrue(slow.frame(9, 0, 13000 * MS));
        assertEquals("Ground after a change of world: 21 chunks in 9.6 s, longest gap 0.5 s, 20 before the position, 1 sent twice; first seen after 9.8 s, all in view after 9.9 s, 0 pieces waited over 1 s, 0 FPS; repaired: 0 pieces looked at too early, 0 chunks empty at first", slow.line(13000 * MS));
    }

    @Test void whatNeverShowsIsSaid() {
        Arrival.Change half = new Arrival.Change(0);
        half.position(10 * MS);
        half.chunk(1, 1, 20 * MS);
        for (int at = 30; at <= 60000; at += 10) assertFalse(half.frame(3, 7, at * MS));
        assertTrue(half.frame(3, 7, 60001 * MS));
        assertTrue(half.line(60001 * MS).contains("0 before the position, 0 sent twice; first seen after 0.0 s, all in view never, 7 pieces waited over 1 s"), half.line(60001 * MS));
    }
}

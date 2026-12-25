package com.atw.rebrand.connect;

import static com.atw.rebrand.connect.Arrival.Answer.*;
import static com.atw.rebrand.connect.Arrival.Now.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ArrivalTest {
    private long now = 5_000;
    private final Arrival arrival = new Arrival(() -> now);

    private Arrival.Answer tick(Arrival.Now what, int chunks, boolean front, boolean drawn) {
        now += 50;
        return arrival.tick(what, chunks, front, drawn);
    }

    @Test void thereOnceWhatIsInFrontWasDrawnForTwoTicks() {
        for (int i = 0; i < 40; i++) assertEquals(WAITING, tick(CONNECTING, 0, false, false));
        assertEquals(WAITING, tick(WORLD, 10, false, false));
        assertEquals(WAITING, tick(WORLD, 90, true, false));
        assertEquals(WAITING, tick(WORLD, 120, true, true));
        assertEquals(WAITING, tick(WORLD, 140, true, false));
        assertEquals(WAITING, tick(WORLD, 150, true, true));
        assertEquals(THERE, tick(WORLD, 160, true, true));
        // Whatever comes later: a menu the player opens is not a reason any more.
        assertEquals(THERE, tick(OTHER, 0, false, false));
    }

    @Test void theEdgeOfAWorldIsWaitedForOnlyUntilNoMoreComes() {
        assertEquals(WAITING, tick(WORLD, 30, false, true));
        assertEquals(WAITING, tick(WORLD, 60, false, true));
        for (int i = 0; i < 4; i++) assertEquals(WAITING, tick(WORLD, 60, false, true));
        assertEquals(THERE, tick(WORLD, 60, false, true));
    }

    @Test void anyOtherScreenIsShownAtOnce() {
        assertEquals(WAITING, tick(CONNECTING, 0, false, false));
        assertEquals(SHOW, tick(OTHER, 0, false, false));
        assertEquals(SHOW, tick(WORLD, 90, true, true));
    }

    @Test void aServerThatNeverAnswersGetsTwentySeconds() {
        for (int i = 0; i < 399; i++) assertEquals(WAITING, tick(CONNECTING, 0, false, false));
        assertEquals(SHOW, tick(CONNECTING, 0, false, false));
    }

    @Test void anEmptyWorldIsShownAsItIs() {
        for (int i = 0; i < 50; i++) assertEquals(WAITING, tick(WORLD, 0, false, true));
        assertEquals(SHOW, tick(WORLD, 0, false, true));
    }

    @Test void aWorldThatIsNeverReadyIsShownToo() {
        for (int i = 0; i < 50; i++) assertEquals(WAITING, tick(WORLD, i + 1, true, false));
        assertEquals(THERE, tick(WORLD, 60, true, false));
    }

    @Test void theNextServerBehindTheFirstStartsAnew() {
        for (int i = 0; i < 40; i++) assertEquals(WAITING, tick(WORLD, i + 1, true, false));
        assertEquals(WAITING, tick(CONNECTING, 0, false, false));
        for (int i = 0; i < 40; i++) assertEquals(WAITING, tick(WORLD, i + 1, true, false));
        assertEquals(WAITING, tick(WORLD, 41, true, true));
        assertEquals(THERE, tick(WORLD, 41, true, true));
    }
}

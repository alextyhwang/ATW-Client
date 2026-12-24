package com.atw.optimalzone.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MapWheelTest {
    private static final long MS = 1_000_000L;

    @Test void everyNotchIsAStep() {
        MapWheel wheel = new MapWheel();
        for (int i = 0; i < 4; i++) assertEquals(1, wheel.step(120, i * 20 * MS));
        assertEquals(-1, wheel.step(-240, 100 * MS));
    }

    @Test void fingersTakeAWhileForTheNextStep() {
        MapWheel wheel = new MapWheel();
        int steps = 0;
        for (int i = 0; i < 60; i++) steps += wheel.step(12, i * 8 * MS);
        assertEquals(3, steps);
        assertEquals(0, wheel.step(-12, 60 * 8 * MS), "turning back starts from nothing");
    }

    @Test void slowNotchesThatComeAloneCount() {
        MapWheel wheel = new MapWheel();
        for (int i = 0; i < 3; i++) assertEquals(-1, wheel.step(-12, i * 400 * MS));
    }
}

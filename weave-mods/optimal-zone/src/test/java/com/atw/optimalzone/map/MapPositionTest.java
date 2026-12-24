package com.atw.optimalzone.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MapPositionTest {
    @Test void writesOneDigitAndOnlyWhenItChanges() {
        MapPosition position = new MapPosition();
        assertTrue(position.at(206.5, 90, -261.46));
        assertEquals("206.5, 90.0, -261.5", position.toString());
        assertFalse(position.at(206.51, 90.02, -261.54));
        assertTrue(position.at(-0.31, 90, 0.04));
        assertEquals("-0.3, 90.0, 0.0", position.toString());
    }
}

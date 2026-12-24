package com.atw.optimalzone.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MapPlaceTest {
    @Test void cornersKeepTheirMargin() {
        MapPlace place = new MapPlace(0, 0, 0);
        assertEquals(10, place.left(640, 128));
        assertEquals(10, place.top(360, 128, 10));
        place.corner = 1;
        assertEquals(640 - 128 - 10, place.left(640, 128));
        assertEquals(24, place.top(360, 128, 24), "room for what stands there");
        place.corner = 3;
        assertEquals(360 - 128 - 10, place.top(360, 128, 24));
        assertEquals("Bottom right", place.name());
    }

    @Test void aDraggedMapStaysInTheSamePartOfEveryWindow() {
        MapPlace place = new MapPlace(0, 0, 0);
        place.drag(128, 58, 640, 360, 128);
        assertEquals("Your own", place.name());
        assertEquals(128, place.left(640, 128), 0.01);
        assertEquals(58, place.top(360, 128, 10), 0.01);
        assertEquals(0.25 * (1000 - 128), place.left(1000, 128), 0.01);
    }

    @Test void itCannotLeaveTheScreenAndFindsEdgesAndMiddle() {
        MapPlace place = new MapPlace(0, 0, 0);
        place.drag(-50, 900, 640, 360, 128);
        assertEquals(0, place.left(640, 128));
        assertEquals(360 - 128, place.top(360, 128, 10));
        place.drag(253, 13, 640, 360, 128);
        assertEquals(256, place.left(640, 128), 0.01);
        assertEquals(10, place.top(360, 128, 10), 0.01);
        assertEquals(0, place.left(100, 128), "a window smaller than the map");
    }

    @Test void brokenNumbersFromAFileAreHarmless() {
        MapPlace place = new MapPlace(9, Float.NaN, -3);
        assertEquals(0, place.corner);
        assertEquals(0, place.x + place.y);
        assertEquals(1, new MapPlace(4, 7, 0).x);
    }
}

package com.atw.optimalzone.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MapMarkTest {
    private int shapes;
    private final MapPen pen = (x1, y1, x2, y2, x3, y3, x4, y4, argb) -> shapes++;

    private MapMark draw(double dx, double dz, boolean round, boolean far, double sin, double cos) {
        MapMark mark = new MapMark(null, "base", 0x3366FF, dx, 64, dz);
        shapes = 0;
        MapArt.waypoint(pen, mark, 100, 100, 62, round, MapProjection.CORNER, dx, 0, dz, sin, cos, 1, far);
        return mark;
    }

    @Test void aWaypointStandsOnItsPlace() {
        // Facing north: east is to the right, south below.
        MapMark mark = draw(20, 10, false, true, 0, -1);
        assertTrue(mark.shown && mark.under(120, 108));
        assertEquals(120, mark.shownX, 0.001);
        assertEquals(100 + 10 * MapProjection.CORNER.depth, mark.shownY, 0.001);
        assertEquals('B', mark.letter);
    }

    @Test void farOnesStayInsideTheFrameAndPointTheRightWay() {
        for (boolean round : new boolean[] {false, true}) for (int angle = 0; angle < 360; angle += 15) {
            double dx = 900 * Math.cos(Math.toRadians(angle)), dz = 900 * Math.sin(Math.toRadians(angle));
            MapMark mark = draw(dx, dz, round, true, 0, -1);
            float x = mark.shownX - 100, y = mark.shownY - 100;
            assertTrue(mark.shown);
            assertTrue((round ? Math.hypot(x, y) : Math.max(Math.abs(x), Math.abs(y))) < 62 - MapArt.MARK, "inside at " + angle);
            assertEquals(Math.atan2(dz * MapProjection.CORNER.depth, dx), Math.atan2(y, x), 0.001);
        }
        assertTrue(shapes > 0);
        MapMark none = draw(900, 0, false, false, 0, -1);
        assertFalse(none.shown || none.under(none.shownX, none.shownY));
        assertEquals(0, shapes);
    }

    @Test void aDarkWaypointIsLightEnoughToBeSeen() {
        assertTrue(MapMark.light(new MapMark(null, "", 0x231E0C, 0, 0, 0).color) >= 0.3);
        assertEquals(0x3366FF, new MapMark(null, "", 0xFF3366FF, 0, 0, 0).color, "others stay");
    }

    @Test void everyLetterAndDigitHasAShapeAndOthersNone() {
        for (char c = '0'; c <= '9'; c++) assertTrue(MapLetters.has(c));
        for (char c = 'A'; c <= 'Z'; c++) assertTrue(MapLetters.has(c));
        assertEquals(' ', new MapMark(null, "\u00e9t\u00e9", 0, 0, 0, 0).letter);
        assertEquals('W', new MapMark(null, "", 0, 0, 0, 0).letter);
    }
}

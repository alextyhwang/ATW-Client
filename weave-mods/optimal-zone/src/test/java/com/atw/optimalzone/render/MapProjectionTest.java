package com.atw.optimalzone.render;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MapProjectionTest {
    @Test void boundsFollowHeightOnlyEditsEmptiedColumnsAndWorldChanges() {
        HeightRange range = new HeightRange();
        assertEquals(0, range.min());
        assertEquals(0, range.max());
        range.replace(0, 64 << 24);
        range.replace(0, 64 << 24);
        range.replace(64 << 24, 255 << 24);
        assertEquals(64, range.min());
        assertEquals(255, range.max());
        range.replace(64 << 24, 0);
        assertEquals(255, range.min());
        range.replace(255 << 24, 0);
        assertEquals(0, range.min());
        assertEquals(0, range.max());
        range.replace(0, 85 << 24);
        assertEquals(85, range.max());
        range.clear();
        assertEquals(0, range.min());
        assertEquals(0, range.max());
    }

    @Test void terrainAndMarkersAgreeThroughTurnsAndZoom() {
        for (MapProjection view : MapProjection.values()) {
            for (int angle = -180; angle <= 180; angle += 5) {
                double c = Math.cos(Math.toRadians(angle)), s = Math.sin(Math.toRadians(angle));
                for (double zoom : new double[]{0.5, 0.75, 1, 1.5, 2}) {
                    double scale = view.scale / zoom;
                    double x = (-7 * c + 4 * s) * scale;
                    double y = view.screenY(7 * s + 4 * c, 6) * scale;
                    double ground = view.groundY(y / scale) + 6 * view.lift / view.depth;
                    assertEquals(7, -c * x / scale + s * ground, 1e-6);
                    assertEquals(-4, -s * x / scale - c * ground, 1e-6);
                }
            }
        }
    }

    @Test void bothViewsStayInsideTheRingAtMaximumZoomOutAndHeight() {
        for (MapProjection view : new MapProjection[]{MapProjection.CORNER, MapProjection.EXPANDED}) {
            boolean circle = view == MapProjection.EXPANDED;
            double radius = (circle ? 124 : 62) / view.scale;
            double ray = (MapProjection.relief(MapProjection.MAX_RISE) + 1.501) * view.lift / view.depth / (circle ? 2 : 1.5);
            assertTrue(ray <= 10.55);
            double extent = Math.hypot(circle ? 0 : radius, view.groundY(radius) + ray);
            assertTrue(extent + 2 < (circle ? 126 : 92));
            assertTrue(view.screenY(0, 10) > view.screenY(0, 100));
            assertTrue(view.screenY(0, 100) > view.screenY(0, 200));
            assertEquals(view.screenY(0, 200), view.screenY(0, 256));
            assertEquals(-view.screenY(0, 150), view.screenY(0, -150));
            assertTrue(view.screenY(0, 5) < 0);
            assertTrue(view.markerFit(60, 60, 62, circle) < 1);
            assertEquals(1, view.markerFit(0, 0, 62, circle));
        }
        assertEquals(7, MapProjection.FLAT.screenY(7, 100));
    }
}

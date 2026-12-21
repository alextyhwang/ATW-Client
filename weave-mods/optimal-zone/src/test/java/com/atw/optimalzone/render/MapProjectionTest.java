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

    @Test void textureDistinguishesEverySurfaceAndVoidIncludingTheTopLayer() {
        HeightRange range = new HeightRange();
        int old = 0;
        for (int y = 0; y < 256; y++) {
            int pixel = HeightRange.pack(y, 0x556677);
            assertEquals(y + 1, HeightRange.top(pixel));
            range.replace(old, pixel);
            assertEquals(y + 1, range.min());
            assertEquals(y + 1, range.max());
            old = pixel;
        }
        range.replace(old, 0x101018);
        assertEquals(0, range.max());
        assertEquals(0, range.min());
    }

    @Test void bothViewsKeepFullHeightWithoutFlatteningHighRoofs() {
        for (MapProjection view : new MapProjection[]{MapProjection.CORNER, MapProjection.EXPANDED}) {
            boolean circle = view == MapProjection.EXPANDED;
            for (int h = -512; h < 512; h++) {
                assertEquals(-view.lift, view.screenY(7, h + 1) - view.screenY(7, h), 1e-12);
                assertEquals(7, view.groundY(view.screenY(7, h)) + h * view.lift / view.depth, 1e-10);
            }
            assertEquals(-view.screenY(0, 150), view.screenY(0, -150));
            assertTrue(view.screenY(0, 5) < 0);
            assertTrue(view.markerFit(60, 60, 62, circle) < 1);
            assertEquals(1, view.markerFit(0, 0, 62, circle));
        }
        assertEquals(7, MapProjection.FLAT.screenY(7, 100));
    }
}

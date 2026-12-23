package com.atw.optimalzone.map;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MapProjectionTest {
    @Test void boundsFollowHeightOnlyEditsEmptiedColumnsAndWorldChanges() {
        HeightRange range = new HeightRange();
        assertEquals(0, range.min());
        assertEquals(0, range.max());
        range.replace(0, 64);
        range.replace(0, 64);
        range.replace(64, 511);
        assertEquals(64, range.min());
        assertEquals(511, range.max());
        range.replace(64, 0);
        assertEquals(511, range.min());
        range.replace(511, 0);
        assertEquals(0, range.min());
        assertEquals(0, range.max());
        range.replace(0, 85);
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

    @Test void theTextureTellsEverySurfaceOfOldAndNewWorldsApartAndFromTheVoid() {
        for (int[] world : new int[][]{{0, 255}, {-64, 319}}) {
            for (int y = world[0]; y <= world[1]; y++) {
                int level = HeightRange.level(y, world[0]), pixel = HeightRange.pack(level, 0x556677);
                assertEquals(y - world[0] + 2, level);
                assertEquals(level, HeightRange.level(pixel));
                assertNotEquals(0, pixel >>> 24);
                assertEquals(0x556676, pixel & 0xFFFFFE);
            }
        }
        assertEquals(0, HeightRange.level(0x101018));
        assertEquals(HeightRange.HIGHEST, HeightRange.level(4000, -2032));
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

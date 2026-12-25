package com.atw.optimalzone.render;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.optimalzone.map.MapProjection;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MapPoseTest {
    private static MapPose pose(MapProjection view, double x, double feet, double z, double yaw, double blocks) { return new MapPose(view, x, feet, z, Math.sin(yaw), Math.cos(yaw), blocks); }

    /** Where a place of the world is on a map, as the markers are put there. */
    private static double[] mark(MapPose map, double x, double y, double z) {
        double dx = x - map.x(), dz = z - map.z(), pixels = map.view().scale / map.blocks();
        return new double[]{(-dx * map.cos() - dz * map.sin()) * pixels, map.view().screenY(dx * map.sin() - dz * map.cos(), y - map.feet()) * pixels};
    }

    @Test void walkingJumpingAndZoomingMoveEveryHeightAlike() {
        Random any = new Random(5);
        double[] out = new double[2];
        for (int i = 0; i < 500; i++) {
            MapProjection view = MapProjection.values()[i % 3];
            double yaw = any.nextDouble() * 7;
            MapPose kept = pose(view, 100, 64, -30, yaw, 1.5), now = pose(view, 100 + any.nextDouble() * 4, 64 + any.nextDouble() * 2, -31 + any.nextDouble(), yaw, 1.5 + any.nextDouble());
            double x = 80 + any.nextInt(40), y = 30 + any.nextInt(90), z = -50 + any.nextInt(40);
            double[] here = mark(now, x, y, z), there = mark(kept, x, y, z);
            now.on(kept, here[0], here[1], out);
            assertArrayEquals(there, out, 1e-9);
            assertEquals(0, now.off(kept, 200), 1e-12);
        }
    }

    @Test void aTurnIsRightAtTheFeetAndOffAboveByWhatItSays() {
        Random any = new Random(6);
        double[] out = new double[2];
        for (int i = 0; i < 500; i++) {
            double yaw = any.nextDouble() * 7, turn = any.nextDouble() * 0.05;
            MapPose kept = pose(MapProjection.CORNER, 0, 64, 0, yaw, 1.5), now = pose(MapProjection.CORNER, 0.3, 64, 0.1, yaw + turn, 1.5);
            double x = any.nextInt(60) - 30, z = any.nextInt(60) - 30;
            double[] here = mark(now, x, 64, z);
            now.on(kept, here[0], here[1], out);
            assertArrayEquals(mark(kept, x, 64, z), out, 1e-9);
            double high = 40;
            here = mark(now, x, 64 + high, z);
            now.on(kept, here[0], here[1], out);
            double[] there = mark(kept, x, 64 + high, z);
            assertTrue(Math.hypot(there[0] - out[0], there[1] - out[1]) <= now.off(kept, high) * 1.6 + 1e-9);
        }
    }

    @Test void theSamePoseIsTheSamePoint() {
        MapPose one = pose(MapProjection.EXPANDED, 12.3, 70, -8, 2, 3);
        double[] out = new double[2];
        one.on(one, 17.25, -41.5, out);
        assertArrayEquals(new double[]{17.25, -41.5}, out, 1e-9);
    }
}

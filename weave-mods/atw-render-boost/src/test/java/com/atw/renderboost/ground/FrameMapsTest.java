package com.atw.renderboost.ground;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class FrameMapsTest {
    /** The same place by Minecraft's own steps: glRotate about y, then z twice, with sines. */
    private static double[] theirs(double right, double down, float yaw, int rotation) {
        double x = right, y = down, z = -1.01F * 0.0078125;
        for (double angle : new double[]{180, rotation % 4 * 2 * 360 / 8.0}) {
            double c = Math.cos(Math.toRadians(angle)), s = Math.sin(Math.toRadians(angle)), nx = c * x - s * y;
            y = s * x + c * y;
            x = nx;
        }
        z += 0.4375;
        double c = Math.cos(Math.toRadians(180 - yaw)), s = Math.sin(Math.toRadians(180 - yaw));
        return new double[]{c * x + s * z, y, -s * x + c * z};
    }

    @Test void everyWallAndTurnIsWhereMinecraftPutsIt() {
        double[] at = new double[3];
        for (float yaw : new float[]{0, 90, 180, 270, -90}) for (int rotation = 0; rotation < 8; rotation++) for (double right : new double[]{-0.5, 0.5}) for (double down : new double[]{-0.5, 0.5}) {
            FrameMaps.corner(right, down, FrameMaps.turns(180 + rotation % 4 * 90), FrameMaps.turns(180 - yaw), at);
            assertArrayEquals(theirs(right, down, yaw, rotation), at, 1e-9, yaw + " " + rotation);
        }
    }
}

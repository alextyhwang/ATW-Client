package com.atw.rebrand.look;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BodyTest {
    @Test void everySideFacesOutAndStaysInsideItsTexture() {
        for (boolean slim : new boolean[]{false, true}) for (boolean outer : new boolean[]{false, true}) {
            List<Body.Side> sides = Body.player(slim, outer);
            assertEquals(36, sides.size());
            check(sides, 64);
        }
        check(Body.cape(), 32);
    }

    private static void check(List<Body.Side> sides, int tall) {
        for (int box = 0; box < sides.size(); box += 6) {
            float[] middle = new float[3];
            for (int i = box; i < box + 6; i++) for (float[] c : sides.get(i).corners()) for (int axis = 0; axis < 3; axis++) middle[axis] += c[axis] / 24;
            for (int i = box; i < box + 6; i++) {
                Body.Side side = sides.get(i);
                float out = 0;
                for (float[] c : side.corners()) {
                    out += (c[0] - middle[0]) * side.nx() + (c[1] - middle[1]) * side.ny() + (c[2] - middle[2]) * side.nz();
                    assertTrue(c[3] >= 0 && c[3] <= 64 && c[4] >= 0 && c[4] <= tall, c[3] + "," + c[4]);
                }
                assertTrue(out > 0, "side " + i + " faces inwards");
                assertEquals(1, Math.hypot(Math.hypot(side.nx(), side.ny()), side.nz()), 1e-5);
            }
        }
    }

    @Test void theRightHandIsOnTheViewersLeftAndTheCapeShowsItsOutsideBehind() {
        Body.Side hand = Body.player(false, false).get(12);
        assertEquals(44, hand.corners()[0][3], "front of the right arm");
        assertTrue(hand.corners()[0][0] < hand.corners()[1][0] && hand.corners()[1][0] <= -4);
        Body.Side outside = Body.cape().get(0);
        assertTrue(outside.nz() < -0.9f);
        assertEquals(1, outside.corners()[0][3]);
        assertTrue(outside.corners()[0][0] > outside.corners()[1][0], "read from behind, its left edge is at the viewer's left");
        for (Body.Side side : Body.cape()) for (float[] c : side.corners()) assertTrue(c[2] <= -1.8f && c[1] > 7.7f, "clear of the body: " + c[1] + ", " + c[2]);
    }

    @Test void slimArmsAreOnePixelThinner() {
        assertEquals(16, wide(false));
        assertEquals(14, wide(true));
    }

    private static float wide(boolean slim) {
        List<Float> xs = new ArrayList<>();
        for (Body.Side side : Body.player(slim, false)) for (float[] c : side.corners()) xs.add(c[0]);
        return java.util.Collections.max(xs) - java.util.Collections.min(xs);
    }
}

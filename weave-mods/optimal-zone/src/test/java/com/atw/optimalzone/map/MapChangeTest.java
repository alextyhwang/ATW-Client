package com.atw.optimalzone.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MapChangeTest {
    private static final long FRAME = 4_000_000;
    private final MapChange change = new MapChange();
    private long now = 5_000_000_000L;

    private float frame() { change.step(now += FRAME); return change.room(); }

    @Test void theRoomComesWithinAThirdOfASecondAndGoesTheSameWay() {
        for (boolean room : new boolean[]{true, false}) {
            change.aim(room, now);
            float before = change.room(), first = before;
            int frames = 0;
            while (change.running()) {
                float shown = frame();
                assertTrue(room ? shown >= before : shown <= before);
                assertTrue(Math.abs(shown - before) < 0.035F, "no jump: " + before + " to " + shown);
                before = shown;
                frames++;
            }
            assertEquals(room ? 0 : 1, first);
            assertEquals(room ? 1 : 0, change.room());
            assertEquals(room, change.roomBelow());
            assertEquals(340, frames * FRAME / 1e6, 8);
        }
    }

    @Test void whoTurnsRoundHalfwaySeesItGoBackFromWhereItIs() {
        for (int turn = 5; turn < 80; turn += 7) {
            change.set(false);
            change.aim(true, now);
            for (int i = 0; i < turn; i++) frame();
            float there = change.room();
            change.aim(false, now);
            assertEquals(there, change.room());
            assertEquals(there, frame(), 0.02F);
            assertFalse(change.running() && change.roomBelow(), "the surface stays the lower one");
            for (int i = 0; i < 100; i++) frame();
            assertTrue(change.resting(false));
            assertEquals(0, change.room());
        }
    }

    @Test void nobodyWaitsForAChangeNobodySaw() {
        change.aim(true, now);
        now += 1_000_000_000L;
        frame();
        assertTrue(change.resting(true));
    }

    /** At every place and time the two together cover about as much as one alone, the new one is there around the player first, and nothing lies outside the map. */
    @Test void theTwoTogetherCoverTheWholeMap() {
        for (boolean round : new boolean[]{true, false}) {
            change.set(false);
            change.aim(true, now);
            while (change.running()) {
                for (float away = 1; away < 62; away += 6) for (int way = 0; way < 128; way += 5) {
                    float px = MinimapCircle.x(way) * away, py = MinimapCircle.y(way) * away;
                    float upper = alpha(true, round, px, py), lower = alpha(false, round, px, py);
                    assertTrue(Math.max(upper, lower) > 0.99F, round + " " + away + " " + change.room() + ": " + upper + " " + lower);
                }
                for (boolean upper : new boolean[]{true, false}) change.ground(upper, 62, round, (x, y, alpha) -> {
                    assertTrue(alpha >= 0 && alpha <= 1);
                    assertTrue(round ? Math.hypot(x, y) <= 62.01 : Math.max(Math.abs(x), Math.abs(y)) <= 62.01, x + " " + y);
                });
                for (int i = 0; i < 9; i++) frame();
            }
        }
    }

    /** What the corners give at a place: each part is a sector between two distances, its alpha running from one to the other. */
    private float alpha(boolean upper, boolean round, float px, float py) {
        float[] found = {0}, corners = new float[12];
        int[] count = {0};
        double away = Math.hypot(px, py);
        change.ground(upper, 62, round, (x, y, a) -> {
            int at = count[0]++ % 4 * 3;
            corners[at] = x; corners[at + 1] = y; corners[at + 2] = a;
            if (at != 9) return;
            double inner = Math.hypot(corners[0], corners[1]), outer = Math.hypot(corners[3], corners[4]);
            if (outer < 0.01 || (px * corners[3] + py * corners[4]) / away / outer < 0.99999 || away < inner || away > outer) return;
            found[0] = Math.max(found[0], (float) (corners[2] + (corners[5] - corners[2]) * (away - inner) / (outer - inner)));
        });
        return found[0];
    }
}

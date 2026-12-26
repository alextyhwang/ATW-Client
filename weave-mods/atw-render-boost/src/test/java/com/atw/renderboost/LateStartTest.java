package com.atw.renderboost;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class LateStartTest {
    /** A game that sends a frame in some milliseconds and a card that needs others, two frames ahead at most: [frames a second, age of a picture's input in ms]. */
    private static double[] play(double game, double card, boolean late) {
        Random random = new Random(3);
        LateStart.Rule rule = new LateStart.Rule();
        double now = 0, age = 0, start = 0, known = 0;
        double[] done = new double[4000];
        for (int i = 2; i < done.length; i++) {
            now += late ? rule.later / 1e6 : 0;
            double read = now;
            now += game * (.9 + .2 * random.nextDouble());
            double waited = (done[i - 1] - now) * 1e6;
            done[i] = Math.max(done[i - 1], now) + card * (.9 + .2 * random.nextDouble());
            // The driver lets nobody run further ahead.
            now = Math.max(now, done[i - 2]);
            // What the card did is known a frame later.
            if (i > 2) rule.learn(known);
            known = waited;
            if (i == 1000) start = done[i];
            if (i > 1000) age += done[i] - read;
        }
        return new double[]{(done.length - 1001) * 1000 / (done[done.length - 1] - start), age / (done.length - 1001)};
    }

    @Test void aSlowCardGetsFreshInputAndNoFrameIsLost() {
        double[] before = play(12, 30, false), after = play(12, 30, true);
        assertTrue(after[1] < before[1] - 12, before[1] + " to " + after[1]);
        assertTrue(after[0] > before[0] * .98, before[0] + " to " + after[0]);
    }

    @Test void nothingChangesWhereTheProcessorIsTheLimit() {
        double[] before = play(8, 3, false), after = play(8, 3, true);
        assertEquals(before[0], after[0], before[0] * .005);
        assertEquals(before[1], after[1], .1);
    }
}

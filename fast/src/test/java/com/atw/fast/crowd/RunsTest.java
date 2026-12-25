package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RunsTest {
    @Test
    void copiesOfAModelInOneDrawAreOneRun() {
        Runs runs = new Runs();
        List<Runs.Run> solid = new ArrayList<>(), glint = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            Runs.Run run = runs.of(solid, i % 2);
            int at = run.add(i, 0, -1);
            run.row(at, 1, 2, 3, i);
        }
        runs.of(glint, 1).add(77, 5, 6);
        assertEquals(2, solid.size());
        assertEquals(5, solid.get(0).count());
        assertTrue(runs.waiting());
        ByteBuffer all = runs.write();
        assertFalse(runs.waiting());
        assertEquals(10 * Runs.STRIDE, all.remaining());
        assertEquals(5, solid.get(1).first());
        assertEquals(9, glint.get(0).first());
        // The second copy of the first model was the third thing.
        assertEquals(2, all.getFloat(Runs.STRIDE + 12));
        assertEquals(77, all.getInt(9 * Runs.STRIDE + 48));
    }

    /** The game prepares several times in a frame, each with a buffer of its own. */
    @Test
    void whatWasSentIsNotSentAgain() {
        Runs runs = new Runs();
        List<Runs.Run> first = new ArrayList<>(), second = new ArrayList<>();
        runs.of(first, 3).add(1, 0, 0);
        runs.write();
        runs.of(second, 3).add(2, 0, 0);
        ByteBuffer more = runs.write();
        assertEquals(Runs.STRIDE, more.remaining());
        assertEquals(2, more.getInt(48));
        assertEquals(0, second.get(0).first());
        runs.clear();
        assertFalse(runs.waiting());
    }
}

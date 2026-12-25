package com.atw.feel;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** LWJGL's line with a mouse of 8,000 movements a second and a window with a pointer: 200 places, 50 events handed over in each frame and used in each tick. */
class MovesTest {
    private final ByteBuffer line = ByteBuffer.allocate(200 * 22);
    private final List<int[]> got = new ArrayList<>();
    private long time = 1_000_000_000_000L;
    private int x;

    private void put(int button, int state, int wheel) {
        ByteBuffer event = ByteBuffer.allocate(22);
        event.put((byte) button).put((byte) state).putInt(x).putInt(7).putInt(wheel).putLong(time).flip();
        if (!Moves.join(line, event) && line.remaining() >= 22) line.put(event);
    }
    private void move(int times) { for (int i = 0; i < times; i++) { x++; time += 125_000; put(-1, 0, 0); } }
    private void frame() {
        line.flip();
        for (int i = 0; i < 50 && line.hasRemaining(); i++) { got.add(new int[]{line.get(), line.get(), line.getInt(), line.getInt(), line.getInt()}); line.getLong(); }
        line.compact();
    }

    @Test void clicksWheelAndDragsKeepTheirOrderAndPlace() {
        List<int[]> made = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            move(100); put(0, 1, 0); made.add(new int[]{0, 1, x, 7, 0});
            move(90); put(-1, 0, 120); made.add(new int[]{-1, 0, x, 7, 120});
            move(37); put(0, 0, 0); made.add(new int[]{0, 0, x, 7, 0});
            frame();
            assertTrue(line.position() < 22, "the line is empty after a frame");
        }
        int next = 0, before = 0;
        for (int[] one : got) {
            assertTrue(one[2] >= before, "a movement passed something"); before = one[2];
            if (one[0] != -1 || one[4] != 0) assertArrayEquals(made.get(next++), one);
        }
        assertEquals(made.size(), next);
        assertTrue(got.size() < 40 * 12, got.size() + " events for 40 frames of 28 ms");
    }

    @Test void draggingEndsWhereThePointerIs() {
        put(0, 1, 0); frame();
        // One movement in each frame, much faster than every 4 ms.
        for (int i = 0; i < 30; i++) { move(3); frame(); assertEquals(x, got.get(got.size() - 1)[2]); }
        // Nobody asks for half a second: enough is left of the way, and its end.
        got.clear(); move(4000); frame(); frame(); frame(); frame();
        assertTrue(got.size() >= 50, "steps of the way: " + got.size());
        assertEquals(x, got.get(got.size() - 1)[2]);
        put(0, 0, 0);
    }

    @Test void slowMiceAndKeysAreLeftAlone() {
        put(0, 0, 0); frame(); got.clear();
        for (int i = 0; i < 20; i++) { x++; time += 8_000_000; put(-1, 0, 0); }
        frame(); assertEquals(20, got.size());
        ByteBuffer key = ByteBuffer.allocate(18);
        assertFalse(Moves.join(line, key));
    }
}

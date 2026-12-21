package com.atw.levelhead;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WaitingRoomFrameTest {
    @Test void aCrowdSharesOneReadForEachFrameForBothResults() {
        WaitingRoomFrame cache = new WaitingRoomFrame();
        Object board = new Object();
        AtomicInteger reads = new AtomicInteger();
        for (int frame = 0; frame < 10; frame++) {
            for (int i = 0; i < 80; i++) {
                assertEquals(frame < 5, cache.check(board, 7, frame, () -> reads.incrementAndGet() <= 5));
            }
        }
        assertEquals(10, reads.get());
    }

    @Test void handlesRingWrapSidebarChangesUnloadAndFailedReads() {
        WaitingRoomFrame cache = new WaitingRoomFrame();
        Object board = new Object();
        assertTrue(cache.check(board, 1, 7, () -> true));
        assertFalse(cache.check(board, 2, 7, () -> false));
        assertTrue(cache.check(new Object(), 2, 7, () -> true));
        assertFalse(cache.check(null, 2, 7, () -> fail("no sidebar")));
        assertTrue(cache.check(board, 2, 7, () -> true));
        cache.clear();
        assertThrows(IllegalStateException.class,
                () -> cache.check(board, 2, 7, () -> { throw new IllegalStateException(); }));
        assertFalse(cache.check(board, 2, 7, () -> false));
    }
}

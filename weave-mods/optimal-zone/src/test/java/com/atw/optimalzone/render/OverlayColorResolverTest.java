package com.atw.optimalzone.render;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class OverlayColorResolverTest {
    @Test void everyoneIsAskedAtTheirOwnMomentAndNeverLaterThanATick() {
        long now = 123_456_789_012L, tick = 50_000_000L;
        int[] parts = new int[10];
        for (int id = 0; id < 100; id++) {
            long until = OverlayColorResolver.until(now, id);
            assertTrue(until > now && until <= now + tick);
            assertEquals(until + tick, OverlayColorResolver.until(until, id));
            parts[(int) ((until - now - 1) * 10 / tick)]++;
        }
        for (int part : parts) assertTrue(part >= 4 && part <= 18, java.util.Arrays.toString(parts));
    }
}

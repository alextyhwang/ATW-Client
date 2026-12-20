package com.atw.optimalzone.render;

import org.junit.jupiter.api.Test;

import static com.atw.optimalzone.render.PlayerHeightLabels.blocks;
import static org.junit.jupiter.api.Assertions.*;

class PlayerHeightLabelsTest {
    @Test void cornerUsesSignedUnclampedDistanceAndSuppressesSubBlockNoise() {
        assertEquals(0, blocks(64.49, 64, false));
        assertEquals(0, blocks(63.51, 64, false));
        assertEquals(1, blocks(64.5, 64, false));
        assertEquals(-1, blocks(63.5, 64, false));
        assertEquals(38, blocks(102.1, 64, false));
        assertEquals(-65, blocks(-1, 64, false));
    }

    @Test void expandedUsesFeetBlockEvenAtSameHeightOrBelowZero() {
        assertEquals(64, blocks(64.999, 64.999, true));
        assertEquals(-1, blocks(-0.01, 95, true));
        assertEquals(205, blocks(205, 50, true));
    }

    @Test void reservesOtherHeadsAndCenterAndClearsOldLabelsEachFrame() {
        PlayerHeightLabels labels = new PlayerHeightLabels();
        labels.begin(false, 62);
        labels.reserve(0, 12);
        labels.reserve(12, 0);
        labels.reserve(-12, 0);
        // A marker at (0, 12) has the center arrow immediately above it.
        labels.reserve(12, 12);
        labels.reserve(-12, 12);
        labels.reserve(0, 24);
        assertFalse(labels.layout(0, 12, 9, true));
        labels.begin(false, 62);
        labels.reserve(0, 12);
        assertTrue(labels.layout(0, 12, 9, true));
        assertTrue(labels.layout(0, 12, 9, true));
        assertTrue(labels.layout(0, 12, 9, true));
        assertFalse(labels.layout(0, 12, 9, true));
    }

    @Test void keepsLabelsWithinTheSquareOrCircleAndTriesAnInwardPosition() {
        PlayerHeightLabels labels = new PlayerHeightLabels();
        labels.begin(false, 62);
        assertTrue(labels.layout(0, -56, 13, true));
        assertFalse(labels.layout(61, 61, 13, false));
        labels.begin(true, 124);
        assertTrue(labels.layout(114, 0, 21, false));
        assertFalse(labels.layout(100, 100, 21, false));
        labels.reserve(-127, 0);
        labels.reserve(127, 0);
        assertTrue(labels.layout(0, 44, 17, true));
    }
}

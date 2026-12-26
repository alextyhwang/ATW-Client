package com.atw.renderboost.terrain;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UnbuiltTest {
    @Test void onlyWhatWasNeverBuiltIsKeptBack() {
        assertTrue(Unbuilt.unbuilt(0, 393216), "a new buffer");
        assertTrue(Unbuilt.unbuilt(0, 4480), "what an older piece left");
        assertFalse(Unbuilt.unbuilt(0, 0), "built and empty: the piece's old water has to go");
        assertFalse(Unbuilt.unbuilt(160, 4480), "built");
    }
}

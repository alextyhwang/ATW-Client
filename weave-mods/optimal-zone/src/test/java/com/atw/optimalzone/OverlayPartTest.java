package com.atw.optimalzone;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class OverlayPartTest {
    private final List<String> said = new ArrayList<>();

    @AfterEach
    void reset() {
        OverlayPart.chat = text -> {};
        OverlayPart.retryAll();
    }

    @Test
    void switchesOffAfterFiveErrorsAndSaysSoOnce() {
        OverlayPart.chat = said::add;
        int[] calls = {0};
        Consumer<Object> work = OverlayPart.MAP.guard(event -> { calls[0]++; throw new IllegalStateException("made up"); });
        for (int i = 0; i < 20; i++) work.accept(null);
        assertEquals(5, calls[0]);
        assertTrue(OverlayPart.MAP.isOff());
        assertFalse(OverlayPart.PATHS.isOff());
        assertEquals(List.of("Map stopped working and is off for now."), said);
        OverlayPart.retryAll();
        work.accept(null);
        assertEquals(6, calls[0]);
    }

    @Test
    void errorsFarApartDoNotCount() {
        long second = 1_000_000_000L;
        for (int i = 1; i <= 50; i++) OverlayPart.ZONE.failed(new IllegalStateException("made up"), i * 3 * second);
        assertFalse(OverlayPart.ZONE.isOff());
    }
}

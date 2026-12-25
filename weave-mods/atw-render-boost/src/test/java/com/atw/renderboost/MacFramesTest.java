package com.atw.renderboost;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.renderboost.terrain.RegionCopies;
import org.junit.jupiter.api.Test;

class MacFramesTest {
    @Test void theWindowIsToldOfOnlyWhenItChangedAndOnceASecond() {
        MacFrames.window();
        long now = System.nanoTime();
        assertTrue(MacFrames.due(now), "a new window");
        now += 4_000_000_000L;
        assertTrue(MacFrames.due(now));
        int told = 0;
        for (int frame = 0; frame < 1000; frame++) if (MacFrames.due(now += 10_000_000)) told++;
        assertEquals(10, told, 1);
        MacFrames.due(now);
        MacFrames.resized(true);
        assertTrue(MacFrames.due(now + 1), "a new size at once");
        assertFalse(MacFrames.due(now + 2));
    }

    @Test void onlyWhatWasAskedForAndOnlyOnAMac() {
        assertTrue(MacOptions.mac("Mac OS X"));
        assertFalse(MacOptions.mac("Windows 11"));
        for (String name : new String[]{"players", "update", "regions"}) {
            assertTrue(MacOptions.on(name, "true"));
            assertTrue(MacOptions.on(name, MacOptions.DEFAULT));
            assertFalse(MacOptions.on(name, "false"));
        }
        assertTrue(MacOptions.on("update", "players,update"));
        assertFalse(MacOptions.on("regions", "players,update"));
    }

    @Test void anOptionThatCannotWorkCountsAsOff() {
        boolean was = RegionCopies.honest;
        try {
            RegionCopies.honest = true;
            assertFalse(RegionCopies.regions(true, false));
            assertTrue(RegionCopies.regions(true, true));
            assertFalse(RegionCopies.regions(false, true));
            RegionCopies.honest = false;
            assertTrue(RegionCopies.regions(true, false));
        } finally { RegionCopies.honest = was; }
    }
}

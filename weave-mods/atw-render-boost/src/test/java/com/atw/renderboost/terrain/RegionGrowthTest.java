package com.atw.renderboost.terrain;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RegionGrowthTest {
    @Test void whereEachGrowthIsAWaitItHappensHalfAsOften() {
        int often = 0, seldom = 0;
        for (int room = 4096; room < 1_200_000; room = RegionGrowth.room(room, room + 1)) often++;
        RegionGrowth.doubles = true;
        try {
            for (int room = 4096; room < 1_200_000; room = RegionGrowth.room(room, room + 1)) seldom++;
            assertTrue(RegionGrowth.room(100_000, 1_000_000) >= 1_000_000);
        } finally { RegionGrowth.doubles = false; }
        assertTrue(seldom * 5 <= often * 3, seldom + " of " + often);
    }

    @Test void aRegionGrowsByHalfButNotBelowItsLeast() {
        assertTrue(RegionGrowth.room(4096, 4100) >= RegionGrowth.LEAST);
        assertEquals(150_000, RegionGrowth.room(100_000, 100_001));
        assertTrue(RegionGrowth.room(100_000, 1_000_000) >= 1_000_000);
        int times = 0;
        for (int room = 4096; room < 1_200_000; room = RegionGrowth.room(room, room + 1)) times++;
        assertTrue(times <= 10, "times " + times);
    }

    @Test void newPiecesShareNoSixtyFourBytes() {
        for (int[] one : new int[][]{{0, 0}, {1, 16}, {16, 16}, {17, 32}, {4100, 4112}}) assertEquals(one[1], RegionGrowth.apart(one[0]));
        assertEquals(0, RegionGrowth.SEAM * 28 % 64);
    }
}

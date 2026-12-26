package com.atw.renderboost.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RegionGapsTest {
    private static final long LATER = RegionGaps.REST;

    @Test void anAreaBeginsWithWhatAreasNeededLately() {
        Arrays.fill(RegionGaps.lately, 0);
        assertEquals(RegionGaps.START, RegionGaps.begin(1));
        for (int held : new int[]{300_000, 18_000, 200_000}) RegionGaps.learn(1, held);
        assertEquals(200_000, RegionGaps.begin(1), 25_000);
        assertEquals(RegionGaps.START, RegionGaps.begin(0));
        assertEquals(0, RegionGaps.begin(3), "water keeps its small buffer until some was seen");
        for (int i = 0; i < 20; i++) RegionGaps.learn(1, 900);
        assertEquals(RegionGrowth.LEAST, RegionGaps.begin(1));
        RegionGaps.learn(1, 5_000_000);
        assertEquals(RegionGaps.MOST, RegionGaps.begin(1));
        Arrays.fill(RegionGaps.lately, 0);
    }

    @Test void aGapRestsBeforeItIsUsed() {
        RegionGaps gaps = RegionGaps.empty();
        gaps.free(100, 40, 5);
        assertEquals(-1, gaps.take(40, 5 + LATER - 1));
        assertEquals(100, gaps.take(40, 5 + LATER));
        assertEquals(-1, gaps.take(4, 5 + LATER));
    }

    @Test void theSmallestGapThatFitsIsTakenAndTheRestStays() {
        RegionGaps gaps = RegionGaps.empty();
        gaps.free(0, 400, 0);
        gaps.free(1000, 80, 0);
        assertEquals(1000, gaps.take(60, LATER));
        assertEquals(1060, gaps.take(20, LATER));
        assertEquals(0, gaps.take(84, LATER));
        assertEquals(84, gaps.take(316, LATER));
    }

    @Test void neighborsBecomeOneOnlyWhenBothRested() {
        RegionGaps gaps = RegionGaps.empty();
        gaps.free(40, 40, 0);
        gaps.free(0, 40, 0);
        gaps.free(80, 40, 10);
        assertEquals(-1, gaps.take(120, LATER));
        assertEquals(0, gaps.take(120, LATER + 10));
    }

    /** Many pieces that come, change and go: no two ever share a corner, and no place is lost. */
    @Test void piecesNeverOverlap() {
        Random random = new Random(7);
        RegionGaps gaps = RegionGaps.empty();
        int[] owner = new int[1 << 20], at = new int[300], size = new int[300];
        Arrays.fill(at, -1);
        int top = 0;
        long now = 0;
        for (int round = 1; round < 60_000; round++) {
            now += LATER / 50;
            int piece = random.nextInt(at.length), wanted = random.nextInt(5) == 0 ? 0 : 4 * (1 + random.nextInt(500));
            if (at[piece] >= 0) { for (int i = 0; i < size[piece]; i++) { assertEquals(piece + 1, owner[at[piece] + i]); owner[at[piece] + i] = 0; } gaps.free(at[piece], size[piece], now); }
            at[piece] = -1;
            if (wanted == 0) continue;
            int to = gaps.take(wanted, now);
            if (to < 0) { to = top; top += wanted; }
            for (int i = 0; i < wanted; i++) { assertEquals(0, owner[to + i]); owner[to + i] = piece + 1; }
            at[piece] = to;
            size[piece] = wanted;
        }
        int used = 0;
        for (int i = 0; i < at.length; i++) if (at[i] >= 0) used += size[i];
        assertTrue(top < used * 2, top + " for " + used);
    }
}

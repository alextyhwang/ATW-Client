package com.atw.renderboost;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LobbyTimingTest {
    private static final long SECOND = 1_000_000_000L;
    private final List<String> logs = new ArrayList<>();
    private final LobbyTiming timing = new LobbyTiming(Runnable::run, logs::add);
    private final Object world = new Object();

    @Test void countsOnlyStrictBudgetMissesAndReportsTheWorstFrame() {
        long now = 0;
        timing.frame(now, world, 2, 2560, 1440, 12);
        for (int i = 1; i <= 2480; i++) timing.frame(now += 4_000_000L, world, 8, 2560, 1440, 12);
        for (int ms : new int[]{5, 10, 15, 25}) timing.frame(now += ms * 1_000_000L, world, 1, 2560, 1440, 12);
        assertTrue(logs.isEmpty());
        timing.frame(now + 26_000_000L, world, 4, 2560, 1440, 12);
        assertEquals("[ATW Lobby] 2560x1440 chunks=12 players=1-8 frames=2485 fps=248.5 "
                + "p50=4.000 p95=4.000 p99=4.000 max=26.000 over240=5 over120=4 over60=2 over40=1"
                + " over237=5 p999=15.000 over360=2485 drawsPerFrame=0.00", logs.get(0));
    }

    @Test void countsRenderEventsSeparatelyFromLoadedPlayersAndDropsInterruptedFrames() {
        timing.frame(0, world, 80, 800, 600, 12);
        timing.playerDraw();
        timing.frame(SECOND, null, 0, 800, 600, 12);
        timing.frame(2 * SECOND, world, 80, 800, 600, 12);
        timing.playerDraw();
        timing.frame(7 * SECOND, world, 80, 800, 600, 12);
        timing.playerDraw();
        timing.playerDraw();
        timing.frame(12 * SECOND, world, 80, 800, 600, 12);
        assertTrue(logs.get(0).endsWith("drawsPerFrame=1.50"));
        timing.frame(22 * SECOND, world, 80, 800, 600, 12);
        assertTrue(logs.get(1).endsWith("drawsPerFrame=0.00"));
    }

    @Test void checks360HzBeforeMillisecondRounding() {
        long limit = SECOND / 360;
        com.atw.renderboost.benchmark.FrameStatistics stats =
                new com.atw.renderboost.benchmark.FrameStatistics(new long[]{limit, limit + 1}, 2);
        assertEquals(1, stats.over360Hz);
        assertEquals(0, stats.over240Hz);
    }

    @Test void distinguishesCapBudgetFromRefreshBudgetAtNanosecondBoundaries() {
        long cap = SECOND / 237;
        long hz = SECOND / 240;
        com.atw.renderboost.benchmark.FrameStatistics stats =
                new com.atw.renderboost.benchmark.FrameStatistics(new long[]{hz, hz+1, cap, cap+1}, 4);
        assertEquals(3, stats.over240Hz);
        assertEquals(1, stats.over237Hz);
        assertEquals((cap+1) / 1e6, stats.p999Ms);
    }

    @Test void resetsOnInactivityWorldChangeResizeDistanceAndClockDiscontinuity() {
        timing.frame(0, world, 99, 800, 600, 8);
        timing.frame(11 * SECOND, null, 0, 800, 600, 8);
        timing.frame(25 * SECOND, new Object(), 50, 800, 600, 8);
        timing.frame(36 * SECOND, world, 51, 800, 600, 8);
        timing.frame(47 * SECOND, world, 52, 900, 600, 8);
        timing.frame(58 * SECOND, world, 53, 900, 720, 8);
        timing.frame(69 * SECOND, world, 54, 900, 720, 12);
        timing.frame(68 * SECOND, world, 55, 900, 720, 12);
        timing.frame(68 * SECOND, world, 5, 900, 720, 12);
        assertTrue(logs.isEmpty());
        timing.frame(78 * SECOND, world, 6, 900, 720, 12);
        assertEquals(1, logs.size());
        assertTrue(logs.get(0).contains("900x720 chunks=12 players=5-6 frames=1 "));
    }

    @Test void delayedExportUsesFrozenDataAndNeverQueuesABacklog() {
        List<Runnable> pending = new ArrayList<>();
        LobbyTiming delayed = new LobbyTiming(pending::add, logs::add);
        delayed.frame(0, world, 8, 800, 600, 8);
        delayed.frame(10 * SECOND, world, 4, 800, 600, 8);
        for (int i = 11; i <= 20; i++) delayed.frame(i * SECOND, world, 30, 800, 600, 8);
        assertEquals(1, pending.size());
        pending.remove(0).run();
        assertTrue(logs.get(0).contains("players=4-8 frames=1 fps=0.1"));
        delayed.frame(30 * SECOND, world, 1, 800, 600, 8);
        pending.remove(0).run();
        assertTrue(logs.get(1).contains("players=1-30 frames=1 "));
    }
}

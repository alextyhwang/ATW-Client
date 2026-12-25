package com.atw.renderboost.tick;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

public class ActiveChunksTest {
    private static final class World implements ActiveChunks.Visited {
        final List<Long> seen = new ArrayList<>();
        @Override public void atw$visit(int x, int z) { seen.add((long) x << 32 | z & 0xFFFFFFFFL); }
    }

    private static boolean tick(World world, int radius, int[]... players) {
        ActiveChunks.begin();
        assertTrue(ActiveChunks.take());
        for (int[] one : players) if (!ActiveChunks.center(one[0], one[1], radius)) return false;
        return ActiveChunks.visit(world);
    }

    private static Set<Long> around(int radius, int[]... players) {
        Set<Long> all = new HashSet<>();
        for (int[] one : players) for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) all.add((long) (one[0] + x) << 32 | (one[1] + z) & 0xFFFFFFFFL);
        return all;
    }

    @Test void eachChunkOnceInEachRoundTenInATick() {
        for (int[][] players : new int[][][]{{{0, 0}}, {{-1, 127}, {5, 120}, {-1, 127}}, {{-130, 300}, {-140, 290}, {-120, 310}}, {{1875000, -1875000}, {1875003, -1874990}}}) {
            World world = new World();
            Set<Long> wanted = around(8, players);
            for (int round = 0; round < 3; round++) {
                world.seen.clear();
                int ticks = (wanted.size() + 9) / 10;
                for (int i = 0; i < ticks; i++) assertTrue(tick(world, 8, players));
                assertEquals(wanted.size(), world.seen.size());
                assertEquals(wanted, new HashSet<>(world.seen));
            }
        }
    }

    @Test void whoWalksOnVisitsTheNewOnesToo() {
        World world = new World();
        for (int step = 0; step < 400; step++) assertTrue(tick(world, 4, new int[]{step / 20, 0}));
        for (long key : around(4, new int[]{10, 0})) assertTrue(world.seen.contains(key));
    }

    @Test void playersVeryFarAwayAreLeftOut() {
        World world = new World();
        for (int i = 0; i < 40; i++) assertTrue(tick(world, 3, new int[]{0, 0}, new int[]{Integer.MAX_VALUE, 0}, new int[]{0, -500}));
        assertEquals(around(3, new int[]{0, 0}), new HashSet<>(world.seen));
    }

    @Test void onlyTheClientsOwnTickAndOnlyWhenOn() {
        assertFalse(ActiveChunks.take());
        ActiveChunks.bits = false;
        try {
            ActiveChunks.begin();
            assertFalse(ActiveChunks.take());
            assertFalse(ActiveChunks.visit(new World()));
        } finally { ActiveChunks.bits = true; }
        assertFalse(tick(new World(), 65, new int[]{0, 0}));
        assertFalse(ActiveChunks.visit(new World()));
    }
}

package com.atw.optimalzone.map;

import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Caves and rooms on made-up worlds of blocks: when the map changes, and what it shows then. */
class InsideTest {
    private static final byte AIR = 0, STONE = 1, PLANKS = 2, LEAF = 3, WATER = 4, CHEST = 5, ORE = 6, TORCH = 7, DOOR = 8, LAVA = 9;
    private static final int[] COLORS = {0, 0x707070, 0x8F7748, 0x007C00, 0x4040FF, 0xE0A030, 0x00FFFF, 0xFFFF00, 0x8F7748, 0xE8731C};
    private static final int WIDE = 320, HIGH = 128, HALF = WIDE / 2;

    /** Ground up to 63 everywhere, until something is built. */
    private static final class Blocks implements Ground {
        final byte[] all = new byte[WIDE * WIDE * HIGH];
        int loadedTo = HALF;

        void fill(int x1, int y1, int z1, int x2, int y2, int z2, byte what) {
            for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) all[at(x, y, z)] = what;
        }

        /** A house: floor at y, room for people up to y + high, then a ceiling. */
        void house(int x1, int z1, int x2, int z2, int y, int high) {
            fill(x1, y, z1, x2, y + high + 1, z2, PLANKS);
            fill(x1 + 1, y + 1, z1 + 1, x2 - 1, y + high, z2 - 1, AIR);
        }

        private static int at(int x, int y, int z) { return ((z + HALF) * WIDE + x + HALF) * HIGH + y; }
        private byte get(int x, int y, int z) { return y < 0 || y >= HIGH ? AIR : all[at(x, y, z)]; }

        @Override public int bottom() { return 0; }
        @Override public boolean roofed(int x, int z) { return false; }
        @Override public boolean loaded(int x, int z) { return x >= -HALF && x < loadedTo && z >= -HALF && z < HALF; }
        @Override public int top(int x, int z) { return below(x, HIGH, z); }
        @Override public int below(int x, int y, int z) {
            for (y = Math.min(y, HIGH - 1); y >= 0; y--) if (get(x, y, z) != AIR) return y;
            return NONE;
        }
        @Override public int foot(int x, int y, int z) {
            while (y > 0 && get(x, y - 1, z) != AIR) y--;
            return y;
        }
        @Override public int matter(int x, int y, int z) {
            byte what = get(x, y, z);
            return what == AIR || what == TORCH || what == DOOR ? OPEN : what == WATER || what == LAVA ? LIQUID : what == LEAF ? LEAVES : SOLID;
        }
        @Override public int color(int x, int y, int z) { return COLORS[get(x, y, z)]; }
        @Override public void release() {}
    }

    private static final class Sheet implements MapSheet {
        final int[] data;
        Sheet(String name, int width, int height) { data = new int[width * height]; }
        @Override public int[] data() { return data; }
        @Override public void upload(int x, int y, int w, int h) {}
    }

    private final Blocks blocks = new Blocks();
    private final Object world = new Object();
    private final Inside inside = new Inside(Sheet::new, text -> fail(text));
    private final TerrainCache surface = TerrainCache.small(Sheet::new, text -> fail(text));
    private double x = 0.5, feet = 64, z = 0.5;

    @BeforeEach void ground() {
        blocks.fill(-HALF, 0, -HALF, HALF - 1, 63, HALF - 1, STONE);
    }

    private void ticks(int count) {
        for (int i = 0; i < count; i++) {
            inside.tick(world, blocks, x, feet, z, true);
            // As both clients do it. A frame long after ends a change at once.
            surface.tick(world, blocks, x, feet, z, inside.opening(feet), inside.active() ? TerrainCache.PREWARM_NANOS : TerrainCache.BUDGET_NANOS, inside.active() ? TerrainCache.PREWARM_SAMPLES : TerrainCache.MOST_SAMPLES);
            inside.show(surface, 60);
            inside.change().step(System.nanoTime() + 1_000_000_000L);
        }
    }

    /** Ticks until the map changes, at most limit. */
    private int until(boolean active, int limit) {
        for (int i = 1; i <= limit; i++) {
            ticks(1);
            if (inside.active() == active) return i;
        }
        return fail("still " + !active + " after " + limit);
    }

    private void settle() {
        until(true, 40);
        ticks(260);
    }

    private int pixel(int px, int pz) {
        TerrainCache cache = inside.cache();
        int tx = (int) Math.floor(cache.textureX(MapProjection.FLAT, 0, 0, px + 0.5, 0, 1, 1)), ty = (int) Math.floor(cache.textureY(MapProjection.FLAT, 0, 0, pz + 0.5, 0, 1, 1));
        return cache.surfaceSheet().data()[(ty & 255) * 256 + (tx & 255)];
    }

    /** The height of what the map shows there, or -2 for nothing. */
    private int height(int px, int pz) { return HeightRange.level(pixel(px, pz)) - 2; }

    private void shown(int expected, int px, int pz) { assertEquals(expected, height(px, pz), "at " + px + " " + pz); }

    // ---- when

    @Test void aHouseOpensSoonAndTheSurfaceComesBackOutside() {
        blocks.house(-4, -4, 4, 4, 63, 3);
        int in = until(true, 40);
        assertTrue(in >= Inside.SURE_TICKS && in <= Inside.SURE_TICKS + 6, "after " + in);
        ticks(Inside.AGAIN_WITHIN);
        assertTrue(inside.active());
        z = 12.5;
        int out = until(false, 60);
        assertTrue(out >= Inside.LEAVE_TICKS && out <= Inside.LEAVE_TICKS + 6, "after " + out);
    }

    @Test void treesBridgesAndOverhangsLeaveTheSurface() {
        blocks.fill(-3, 67, -3, 3, 69, 3, LEAF);
        blocks.fill(0, 68, 0, 0, 68, 0, STONE); // a branch
        ticks(200);
        assertFalse(inside.active(), "tree");
        blocks.fill(-40, 67, -2, 40, 67, 2, STONE);
        ticks(200);
        assertFalse(inside.active(), "bridge");
        blocks.fill(-40, 64, 3, 40, 90, 20, STONE);
        ticks(200);
        assertFalse(inside.active(), "overhang at a cliff");
        assertEquals(65, inside.opening(feet), "but the surface opens there");
    }

    @Test void runningUnderThingsAndThroughDoorsDoesNotFlicker() {
        // Every ten blocks something overhead, five blocks of it, with a wall on one side.
        for (int at = -100; at < 100; at += 10) {
            blocks.fill(at, 67, -3, at + 4, 67, 3, STONE);
            blocks.fill(at, 64, 3, at + 4, 66, 3, STONE);
        }
        for (x = -100; x < 90; x += 0.28) {
            ticks(1);
            assertFalse(inside.active(), "at " + x);
            assertEquals(Ground.NONE, inside.opening(feet));
        }
        // To and fro in a doorway.
        blocks.fill(-20, 64, -20, 20, 80, 20, AIR);
        blocks.house(-5, -5, 5, 5, 63, 3);
        blocks.fill(0, 64, 5, 0, 65, 5, AIR);
        x = 0.5;
        z = 0.5;
        until(true, 40);
        int changes = 0;
        boolean before = true;
        for (int i = 0; i < 400; i++) {
            z = 5.5 + 1.5 * Math.sin(i / 6.0);
            ticks(1);
            if (inside.active() != before) changes++;
            before = inside.active();
        }
        assertTrue(changes <= 400 / Inside.AGAIN_WITHIN, changes + " changes in 400 ticks");
    }

    @Test void aHoleInTheRoofDoesNotEndACave() {
        blocks.fill(-30, 40, -2, 30, 43, 2, AIR);
        blocks.fill(-1, 44, -1, 1, 63, 1, AIR);
        feet = 40;
        x = -20;
        until(true, 40);
        for (; x < 20; x += 0.2) {
            ticks(1);
            assertTrue(inside.active(), "at " + x);
        }
    }

    @Test void underARoofWithoutEndTheMapIsAlwaysTheSlice() {
        blocks.fill(-HALF, 100, -HALF, HALF - 1, 127, HALF - 1, STONE);
        until(true, 40);
        feet = 80; // flying
        ticks(100);
        assertTrue(inside.active());
        blocks.fill(0, 64, 0, 0, 79, 0, STONE);
        feet = 128; // above it
        until(false, 60);
    }

    @Test void anotherWorldStartsAgain() {
        blocks.house(-4, -4, 4, 4, 63, 3);
        until(true, 40);
        inside.tick(new Object(), blocks, x, feet, z, true);
        assertFalse(inside.active());
        until(true, 40);
        inside.reset();
        assertFalse(inside.active(), "switched off");
        until(true, 40);
        ticks(100);
        shown(63, 0, 0);
    }

    // ---- what

    @Test void aRoomShowsFloorWallsAndFurniture() {
        blocks.house(-6, -6, 6, 6, 63, 4);
        blocks.fill(0, 64, -5, 0, 67, 5, PLANKS); // two rooms
        blocks.fill(0, 64, 2, 0, 65, 2, DOOR);
        blocks.fill(3, 64, 3, 3, 64, 3, CHEST);
        blocks.fill(4, 64, -3, 4, 64, -3, TORCH);
        x = -3;
        settle();
        shown(63, -3, 0);
        shown(63, 3, 0);
        shown(63, 0, 2);
        shown(65, 0, 0);
        shown(65, 6, 0);
        shown(65, 6, 6);
        shown(64, 3, 3);
        shown(63, 4, -3);
        int chest = pixel(3, 3);
        assertTrue((chest >> 16 & 255) > (chest & 255) + 60, "a chest is seen by its color");
        assertEquals(63, height(20, 0), "the ground outside, which everybody sees");
        assertTrue((pixel(20, 0) >> 8 & 255) < (0x70 * 5 >> 2), "and a little darker");
    }

    @Test void everyFloorOfAHouseHasItsOwnMap() {
        blocks.house(-8, -8, 8, 8, 63, 3);
        blocks.house(-8, -8, 8, 8, 67, 3);
        blocks.fill(-8, 67, -8, 8, 67, 8, PLANKS);
        for (int i = 0; i < 4; i++) { // stairs from 64 up to the floor at 67, and the hole above them
            blocks.fill(i, 64, 6, i, 64 + i, 7, PLANKS);
            blocks.fill(i, 65 + i, 6, i, 68 + i, 7, AIR);
        }
        blocks.fill(3, 67, 6, 3, 67, 7, PLANKS);
        blocks.fill(-6, 68, -6, -6, 68, -6, CHEST);
        z = -3;
        settle();
        shown(63, -6, -6);
        shown(64, 0, 6);
        shown(65, 1, 6);
        feet = 68;
        ticks(300);
        assertTrue(inside.active());
        shown(68, -6, -6);
        shown(67, 5, 0);
        shown(65, 1, 6);
        feet = 64;
        ticks(300);
        shown(63, -6, -6);
        shown(63, 5, 0);
    }

    /** Goes there and says how many places between the corners are not yet as they will be when the map changes. */
    private int unfinished(double toX, double toZ, int x1, int z1, int x2, int z2) {
        x = toX;
        z = toZ;
        until(true, 60);
        int wide = x2 - x1 + 1;
        int[] first = new int[wide * (z2 - z1 + 1)];
        for (int i = 0; i < first.length; i++) first[i] = pixel(x1 + i % wide, z1 + i / wide);
        ticks(300);
        int wrong = 0;
        for (int i = 0; i < first.length; i++) if (first[i] != pixel(x1 + i % wide, z1 + i / wide)) wrong++;
        return wrong;
    }

    @Test void theRoomIsWholeWhenItsMapComesOnEveryVisit() {
        blocks.house(-10, -8, 10, 8, 63, 4);
        blocks.house(-10, -8, 10, 8, 68, 4);
        blocks.fill(0, 64, 8, 0, 65, 8, AIR);
        blocks.house(16, -8, 30, 8, 63, 7);
        z = 16.5;
        ticks(200);
        for (int visit = 1; visit <= 3; visit++) {
            assertEquals(0, unfinished(0.5, 0.5, -10, -8, 10, 8), "visit " + visit);
            z = 16.5;
            until(false, 60);
            ticks(visit * 60);
        }
        assertEquals(0, unfinished(23.5, 0.5, 16, -8, 30, 8), "the house next door");
    }

    @Test void whatAnEarlierVisitFoundIsNotTheRoomOneIsIn() {
        blocks.house(-4, -4, 4, 4, 63, 3);
        Slice slice = new Slice((px, pz) -> {});
        assertFalse(slice.knows(8));
        slice.begin(blocks, 0, 64, 0, 66);
        assertFalse(slice.knows(8), "nothing looked at yet");
        slice.step(blocks, Long.MAX_VALUE);
        assertTrue(slice.knows(8));
        slice.renew();
        assertFalse(slice.knows(8), "found before");
        slice.begin(blocks, 0, 64, 0, 66);
        assertFalse(slice.knows(8));
        slice.step(blocks, Long.MAX_VALUE);
        assertTrue(slice.knows(8));
    }

    @Test void treesBeyondItsReachAreWholeBelowTheCutAndBareAboveIt() {
        blocks.house(-8, -8, 8, 8, 63, 3);
        blocks.house(-8, -8, 8, 8, 67, 3);
        blocks.fill(12, 64, -8, 30, 80, 8, STONE); // a yard nobody gets into
        blocks.fill(13, 64, -7, 29, 80, 7, AIR);
        blocks.fill(16, 65, -2, 18, 66, 0, LEAF);
        blocks.fill(23, 65, -2, 25, 69, 0, LEAF);
        settle();
        shown(66, 17, -1);
        shown(63, 24, -1);
        feet = 68;
        ticks(300);
        shown(66, 17, -1);
        shown(69, 24, -1);
        feet = 64;
        ticks(300);
        shown(63, 24, -1);
    }

    @Test void hillsAndRoofsAroundFollowTheHeightOfTheFloorWithinASecond() {
        blocks.house(-4, -4, 4, 4, 63, 4);
        blocks.house(-4, -4, 4, 4, 68, 4);
        blocks.house(-4, -4, 4, 4, 58, 3);
        blocks.fill(20, 64, -40, 60, 69, 40, STONE);
        settle();
        shown(-2, 40, 0);
        shown(63, 40, 60);
        feet = 69;
        ticks(35);
        shown(69, 40, 0);
        shown(63, 40, 60);
        feet = 59;
        ticks(35);
        shown(-2, 40, 0);
        shown(-2, 40, 60);
    }

    @Test void nothingAboveTheCutStaysWhereverOneComesFrom() {
        for (int floor = 0; floor < 3; floor++) blocks.house(-4, -4, 4, 4, 53 + 5 * floor, 4);
        blocks.fill(2, 64, 4, 2, 65, 4, AIR);
        for (int i = 0; i < 12; i++) blocks.fill(-100 + 16 * i, 64, 20, -90 + 16 * i, 58 + 2 * i, 60, STONE);
        blocks.house(12, -10, 26, 4, 63, 4);
        blocks.fill(12, 64, -3, 12, 65, -3, AIR);
        java.util.Random random = new java.util.Random(7);
        for (int round = 0; round < 60; round++) {
            if (round % 5 == 0) inside.reset();
            boolean sky = random.nextInt(4) == 0;
            x = sky ? 8.5 : 0.5;
            feet = sky ? 90 : 54 + 5 * random.nextInt(3);
            ticks(random.nextInt(70));
            if (sky) continue;
            ticks(90);
            assertTrue(inside.active());
            for (int px = -110; px <= 110; px++) for (int pz = -110; pz <= 110; pz++) {
                int most = (int) feet + 3; // just under the ceiling
                assertTrue(height(px, pz) <= most, "round " + round + " feet " + feet + ": " + height(px, pz) + " at " + px + " " + pz);
            }
        }
    }

    @Test void aRoofThatArrivesLateClosesWhatWasSeenOverIt() {
        blocks.house(12, -10, 26, 4, 63, 4);
        blocks.house(-6, -6, 6, 6, 63, 12); // the next floor is not there yet
        ticks(30);
        shown(68, 20, 0);
        blocks.fill(-6, 68, -6, 6, 68, 6, PLANKS);
        ticks(60);
        shown(-2, 20, 0);
        shown(63, 0, 0);
    }

    @Test void aCaveFollowsItsSlopesAndShowsWaterAndLava() {
        blocks.fill(-5, 30, -5, 5, 34, 5, AIR);
        for (int i = 0; i < 12; i++) blocks.fill(5 + i, 30 - i, 0, 5 + i, 33 - i, 0, AIR); // down
        for (int i = 0; i < 3; i++) blocks.fill(-6 - i, 30 + i, 0, -6 - i, 32 + i, 0, AIR); // up
        blocks.fill(-3, 29, -3, -2, 29, -2, WATER);
        blocks.fill(2, 29, 2, 3, 29, 3, LAVA);
        feet = 30;
        settle();
        shown(29, 0, 0);
        shown(29, -3, -3);
        shown(29, 2, 2);
        assertTrue((pixel(-3, -3) & 255) > (pixel(-3, -3) >> 16 & 255) + 60, "water");
        assertTrue((pixel(2, 2) >> 16 & 255) > (pixel(2, 2) & 255) + 60, "lava");
        for (int i = 0; i < 12; i++) shown(29 - i, 5 + i, 0);
        for (int i = 0; i < 3; i++) shown(29 + i, -6 - i, 0);
        assertEquals(-2, height(30, 30), "rock");
    }

    @Test void whoWadesSeesTheWaterAndWhoDivesItsGround() {
        blocks.fill(-9, 30, -9, 9, 40, 9, AIR);
        blocks.fill(-9, 30, -9, 9, 30, 9, WATER);
        settleAt(30);
        shown(30, 0, 0);
        shown(30, 5, 5);
        blocks.fill(-9, 31, -9, 9, 36, 9, WATER);
        ticks(300);
        shown(29, 5, 5);
    }

    @Test void nothingGivesAwayACaveWithoutAWayAnOreOrAHiddenRoom() {
        blocks.fill(-5, 30, -5, 5, 33, 5, AIR);
        settleAt(30);
        int[] before = inside.cache().surfaceSheet().data().clone(), under = inside.cache().spanSheet().data().clone();
        // Behind two blocks of rock, on every side, and below and above.
        blocks.fill(8, 30, -5, 20, 33, 5, AIR);
        blocks.fill(10, 30, 0, 10, 30, 0, CHEST);
        blocks.fill(-20, 28, -20, 20, 28, 20, ORE);
        blocks.fill(-20, 35, -20, 20, 36, 20, ORE);
        blocks.fill(-20, 29, -20, -7, 34, 20, ORE);
        blocks.fill(-5, 20, -5, 5, 26, 5, AIR);
        blocks.fill(-20, 30, 8, 20, 33, 8, LAVA);
        ticks(1200);
        assertArrayEquals(before, inside.cache().surfaceSheet().data());
        assertArrayEquals(under, inside.cache().spanSheet().data());
        // One block of a wall is gone, and there is a way.
        blocks.fill(6, 31, 0, 7, 31, 0, AIR);
        ticks(400);
        shown(29, 12, 0);
        shown(30, 10, 0);
    }

    private void settleAt(double y) {
        feet = y;
        settle();
    }

    @Test void theHouseNextDoorStaysClosedBehindItsPorch() {
        blocks.house(-4, -4, 4, 4, 63, 5);
        blocks.fill(4, 64, 0, 4, 65, 0, DOOR);
        blocks.house(12, -20, 50, 20, 63, 5);
        blocks.fill(12, 64, 0, 12, 65, 0, AIR);
        blocks.fill(40, 64, 0, 40, 64, 0, CHEST);
        settle();
        shown(63, 8, 0);
        shown(63, 14, 0);
        shown(-2, 40, 0);
        shown(-2, 30, 10);
    }

    @Test void diggingAndBuildingShow() {
        blocks.fill(-5, 30, -5, 5, 33, 5, AIR);
        settleAt(30);
        shown(31, 6, 0);
        blocks.fill(6, 30, 0, 9, 31, 0, AIR);
        ticks(130);
        shown(29, 9, 0);
        blocks.fill(6, 30, 0, 6, 31, 0, STONE);
        ticks(130);
        shown(-2, 9, 0);
        shown(31, 6, 0);
    }

    @Test void aPitHasNoFloorAndTheEdgeOfTheLoadedWorldIsUnknown() {
        blocks.fill(-20, 60, -20, 50, 62, 20, AIR);
        blocks.fill(4, 0, 4, 8, 62, 8, AIR);
        blocks.loadedTo = 40;
        settleAt(60);
        shown(59, 0, 0);
        shown(-2, 6, 6);
        assertEquals(0x181820, pixel(45, 0));
        blocks.loadedTo = HALF;
        ticks(400);
        shown(59, 45, 0);
    }

    @Test void walkingAlongAWindingCaveShowsWhatALookFromTheEndShows() {
        for (int i = -120; i <= 120; i++) blocks.fill(i, 30, (int) (20 * Math.sin(i / 15.0)) - 2, i, 33, (int) (20 * Math.sin(i / 15.0)) + 2, AIR);
        feet = 30;
        for (x = -100; x <= 20; x += 0.3) {
            z = (int) (20 * Math.sin(Math.floor(x) / 15.0)) + 0.5;
            ticks(1);
        }
        ticks(500);
        Inside fresh = new Inside(Sheet::new, text -> fail(text));
        for (int i = 0; i < 600; i++) fresh.tick(world, blocks, x, feet, z, true);
        int different = 0;
        for (int px = (int) x - 90; px <= x + 90; px++) for (int pz = -90; pz <= 90; pz++) {
            int here = height(px, pz);
            TerrainCache other = fresh.cache();
            int tx = (int) Math.floor(other.textureX(MapProjection.FLAT, 0, 0, px + 0.5, 0, 1, 1)), ty = (int) Math.floor(other.textureY(MapProjection.FLAT, 0, 0, pz + 0.5, 0, 1, 1));
            if (here != HeightRange.level(other.surfaceSheet().data()[(ty & 255) * 256 + (tx & 255)]) - 2) different++;
        }
        assertEquals(0, different);
    }

    // ---- walks: how often the map changes on them. Each says when in the log.

    private void trees() {
        java.util.Random random = new java.util.Random(5);
        for (int i = 0; i < 60; i++) {
            int tx = -60 + 2 * i + random.nextInt(2), tz = 4 + random.nextInt(9);
            blocks.fill(tx - 3, 67, tz - 3, tx + 3, 70, tz + 3, LEAF);
            blocks.fill(tx, 64, tz, tx, 69, tz, PLANKS);
            int bz = tz - 1 - random.nextInt(3); // a branch towards the path
            blocks.fill(tx - 1, 68, bz, tx + 1, 68, tz, PLANKS);
        }
    }

    private int walk(String name, int most, double[]... path) {
        inside.reset();
        x = path[0][0]; z = path[0][1];
        ticks(120);
        String before = inside.active() ? "room" : inside.opening(feet) != Ground.NONE ? "opened" : "surface";
        StringBuilder line = new StringBuilder(name + ": " + before);
        int changes = 0, tick = 0;
        for (int i = 1; i < path.length; i++) {
            double dx = path[i][0] - path[i - 1][0], dz = path[i][1] - path[i - 1][1];
            int steps = Math.max((int) path[i][2], (int) Math.ceil(Math.hypot(dx, dz) / 0.216));
            for (int k = 1; k <= steps; k++) {
                x = path[i - 1][0] + dx * k / steps;
                z = path[i - 1][1] + dz * k / steps;
                ticks(1);
                tick++;
                String now = inside.active() ? "room" : inside.opening(feet) != Ground.NONE ? "opened" : "surface";
                if (now.equals(before)) continue;
                changes++;
                line.append(String.format(java.util.Locale.ROOT, " | %.1f s %s", tick / 20.0, now));
                if (now.equals("room")) {
                    int known = 0, all = 0;
                    for (int px = -44; px <= 44; px++) for (int pz = -44; pz <= 44; pz++) { all++; if ((pixel((int) Math.floor(x) + px, (int) Math.floor(z) + pz) & 0xFFFFFF) != 0x181820) known++; }
                    line.append(" (" + 100 * known / all + "% of it known)");
                }
                before = now;
            }
        }
        System.out.println("WALK " + line);
        assertTrue(changes <= most, line.toString());
        return changes;
    }

    @Test void walksChangeTheMapSeldom() {
        blocks.house(-6, -6, 6, 6, 63, 4);
        blocks.fill(0, 64, 6, 1, 65, 6, AIR);
        blocks.fill(-6, 67, 7, 6, 67, 8, PLANKS); // eaves
        walk("in and out of a house", 2, new double[]{0.5, 20.5, 0}, new double[]{0.5, 0.5, 0}, new double[]{0.5, 0.5, 80}, new double[]{0.5, 20.5, 0}, new double[]{0.5, 20.5, 60});
        walk("waiting in the doorway", 2, new double[]{0.5, 0.5, 0}, new double[]{0.5, 6.5, 0}, new double[]{0.5, 6.5, 100}, new double[]{0.5, 9.5, 0}, new double[]{0.5, 9.5, 60}, new double[]{0.5, 0.5, 0}, new double[]{0.5, 0.5, 60});
        walk("along the eaves", 6, new double[]{-20.5, 7.5, 0}, new double[]{20.5, 7.5, 0}, new double[]{-20.5, 8.5, 0}, new double[]{0.5, 8.5, 0}, new double[]{0.5, 8.5, 60}, new double[]{0.5, 20.5, 0});
        blocks.fill(-20, 64, -20, 20, 80, 20, AIR);
        trees();
        walk("along a tree edge", 0, new double[]{-60.5, 2.5, 0}, new double[]{60.5, 2.5, 0}, new double[]{60.5, 5.5, 0}, new double[]{-60.5, 5.5, 0});
        blocks.fill(-80, 64, -20, 80, 90, 20, AIR);
        for (int i = -60; i < 60; i++) { int out = 2 + Math.floorMod(i / 5, 3); blocks.fill(i, 64, 3, i, 75, 12, STONE); blocks.fill(i, 67, 3 - out, i, 69, 3, STONE); }
        walk("under an uneven overhang", 4, new double[]{-62.5, 0.5, 0}, new double[]{62.5, 0.5, 0});
        blocks.fill(-80, 64, -20, 80, 90, 20, AIR);
        for (int i = -40; i < 40; i++) { blocks.fill(i, 68, -4, i, 68, 6, STONE); if (Math.floorMod(i, 5) < 2) blocks.fill(i, 64, -4, i, 67, -4, STONE); blocks.fill(i, 64, 6, i, 67, 6, STONE); }
        walk("an arcade with pillars", 4, new double[]{-50.5, 1.5, 0}, new double[]{50.5, 1.5, 0}, new double[]{50.5, -3.5, 0}, new double[]{-50.5, -3.5, 0});
    }

    // ---- how much

    /** Diagnostic, as in MinimapTerrainTest: no claim about the host. */
    @Test void whatItCosts() {
        // A hall without end, the most there can be, and a small cave.
        for (int kind = 0; kind < 2; kind++) {
            blocks.fill(-HALF, 0, -HALF, HALF - 1, 127, HALF - 1, STONE);
            if (kind == 0) blocks.fill(-HALF, 64, -HALF, HALF - 1, 90, HALF - 1, AIR);
            else blocks.fill(-20, 64, -3, 20, 67, 3, AIR);
            for (int round = 0; round < 3; round++) {
                inside.reset();
                x = 0.5;
                long[] first = new long[60], rest = new long[200], walk = new long[60];
                for (int i = 0; i < 60; i++) { ticks(1); first[i] = inside.nanos; }
                ticks(300);
                for (int i = 0; i < 200; i++) { ticks(1); rest[i] = inside.nanos; }
                for (int i = 0; i < 60; i++) { x += 0.22; ticks(1); walk[i] = inside.nanos; }
                if (round == 2) System.out.printf("Inside %s ms/tick: first avg %.3f max %.3f, rest avg %.3f max %.3f, walking avg %.3f max %.3f%n", kind == 0 ? "endless hall" : "small cave",
                        Arrays.stream(first).average().orElse(0) / 1e6, Arrays.stream(first).max().orElse(0) / 1e6, Arrays.stream(rest).average().orElse(0) / 1e6, Arrays.stream(rest).max().orElse(0) / 1e6,
                        Arrays.stream(walk).average().orElse(0) / 1e6, Arrays.stream(walk).max().orElse(0) / 1e6);
            }
        }
    }
}

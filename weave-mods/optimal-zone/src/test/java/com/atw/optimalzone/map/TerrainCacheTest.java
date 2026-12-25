package com.atw.optimalzone.map;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The ring cache on a made-up world, the way every Minecraft uses it. */
class TerrainCacheTest {
    private static final int GREY = 0x909090, RED = 0xC04030, SAND = 0xF7E9A3;

    /** Columns of runs, {bottom, top, color} from low to high. Everything else is the ground at 63, or nothing in a void. */
    private static final class Island implements Ground {
        final Map<Long, int[][]> columns = new HashMap<>();
        int bottom, floor = 63, edge = 1000;
        boolean empty, roof;

        void put(int x, int z, int[]... runs) { columns.put((long) x << 32 | z & 0xFFFFFFFFL, runs); }

        private int[][] at(int x, int z) {
            int[][] runs = columns.get((long) x << 32 | z & 0xFFFFFFFFL);
            return runs != null ? runs : empty ? new int[0][] : new int[][]{{bottom, floor, GREY}};
        }

        private int[] run(int x, int y, int z) {
            for (int[] run : at(x, z)) if (run[0] <= y && y <= run[1]) return run;
            return null;
        }

        @Override public int bottom() { return bottom; }
        @Override public boolean roofed(int x, int z) { return roof; }
        @Override public boolean loaded(int x, int z) { return x < edge; }
        @Override public int top(int x, int z) { return below(x, Integer.MAX_VALUE, z); }
        @Override public int below(int x, int y, int z) {
            int found = NONE;
            for (int[] run : at(x, z)) if (run[0] <= y) found = Math.min(run[1], y);
            return found;
        }
        @Override public int matter(int x, int y, int z) { return run(x, y, z) == null ? OPEN : SOLID; }
        @Override public int foot(int x, int y, int z) { return run(x, y, z)[0]; }
        @Override public int color(int x, int y, int z) { return run(x, y, z)[2]; }
        @Override public void release() {}
    }

    private static final class Sheet implements MapSheet {
        final int[] data, sent;
        final int width;
        int uploads;

        Sheet(String name, int width, int height) {
            this.width = width;
            data = new int[width * height];
            sent = new int[width * height];
        }

        @Override public int[] data() { return data; }
        @Override public void upload(int x, int y, int w, int h) {
            uploads++;
            for (int row = y; row < y + h; row++) System.arraycopy(data, row * width + x, sent, row * width + x, w);
        }
    }

    private final Island island = new Island();
    private final Object world = new Object();
    /** One sample per two blocks. */
    private final TerrainCache cache = TerrainCache.big(Sheet::new, text -> fail(text));
    private double x, feet = 64, z;

    private void ticks(int count) {
        for (int i = 0; i < count; i++) {
            cache.tick(world, island, x, feet, z, TerrainCache.indoors(island, x, feet, z), Long.MAX_VALUE / 2, TerrainCache.MOST_SAMPLES);
            if (cache.work.held) continue;
            // What is on the graphics card is what is known here.
            assertArrayEquals(((Sheet) cache.surfaceSheet()).data, ((Sheet) cache.surfaceSheet()).sent);
            assertArrayEquals(((Sheet) cache.spanSheet()).data, ((Sheet) cache.spanSheet()).sent);
        }
    }

    private void fill() { ticks(90); }

    private int slot(int blockX, int blockZ) {
        int tx = (int) Math.floor(cache.textureX(MapProjection.FLAT, 0, 0, blockX, 0, 1, 1)), ty = (int) Math.floor(cache.textureY(MapProjection.FLAT, 0, 0, blockZ, 0, 1, 1));
        return (ty & 255) * 256 + (tx & 255);
    }

    private int pixel(int x, int z) { return cache.surfaceSheet().data()[slot(x, z)]; }
    private int height(int x, int z) { return HeightRange.level(pixel(x, z)) + island.bottom - 2; }
    private int span(int x, int z) { return cache.spanSheet().data()[2 * slot(x, z)]; }
    private int side(int x, int z) { return cache.spanSheet().data()[2 * slot(x, z) + 1]; }
    private static int red(int rgb) { return rgb >> 16 & 255; }
    private static int blue(int rgb) { return rgb & 255; }

    @Test void heightsSurviveInOldAndNewWorlds() {
        for (int bottom : new int[]{0, -64}) {
            island.bottom = bottom;
            island.floor = bottom + 3;
            island.put(20, 0, new int[]{bottom, bottom == 0 ? 255 : 319, RED});
            cache.reset();
            fill();
            assertEquals(bottom == 0 ? 255 : 319, height(20, 0));
            assertEquals(island.floor, height(-20, 0));
        }
    }

    @Test void aTowerThrowsAShadowEastThatFadesAndGoesWithIt() {
        island.put(20, 0, new int[]{0, 73, GREY});
        fill();
        int sun = pixel(0, 0);
        assertTrue(red(sun) > blue(sun));
        assertTrue(red(pixel(22, 0)) < red(sun) && red(pixel(22, 0)) < blue(pixel(22, 0)) + 8, "cool and dark at its foot");
        assertTrue(red(pixel(28, 0)) < red(sun));
        assertEquals(sun, pixel(34, 0));
        assertEquals(sun, pixel(28, 4));
        island.columns.clear();
        ticks(1400);
        assertEquals(sun, pixel(22, 0));
        assertEquals(sun, pixel(28, 0));
    }

    @Test void shadowsReachTheGroundOnlyAcrossGroundNotAcrossGaps() {
        island.empty = true;
        for (int i = -4; i <= 40; i += 2) if (i != 4) island.put(i, 0, new int[]{60, i == 0 ? 80 : 63, GREY});
        fill();
        assertTrue(red(pixel(2, 0)) < red(pixel(6, 0)));
        assertEquals(pixel(20, 0), pixel(6, 0) & 0xFF000000 | pixel(20, 0) & 0xFFFFFF);
        assertEquals(0x101018, pixel(4, 0));
    }

    @Test void aFloatingIslandKnowsItsThicknessTheGapAndTheFloorBelow() {
        island.put(20, 0, new int[]{60, 63, SAND}, new int[]{89, 121, GREY}, new int[]{122, 122, RED});
        // The snowy cap is a run of its own here, so its side begins under it.
        fill();
        assertEquals(122, height(20, 0));
        assertEquals(1, span(20, 0) >> 16 & 255);
        island.put(20, 0, new int[]{61, 62, SAND}, new int[]{89, 121, GREY});
        ticks(120);
        assertEquals(33, span(20, 0) >> 16 & 255);
        assertEquals(89 - 62 - 1, span(20, 0) >>> 24);
        assertEquals(2, side(20, 0) >>> 24);
        island.put(20, 0, new int[]{89, 121, GREY});
        ticks(120);
        assertEquals(0, span(20, 0) >>> 24, "nothing but the void below");
    }

    @Test void theBoundsFollowTheLowestUndersideInView() {
        island.empty = true;
        island.put(20, 0, new int[]{70, 80, GREY});
        fill();
        assertEquals(HeightRange.level(80, 0), cache.maxHeight());
        assertEquals(HeightRange.level(70, 0) - 1, cache.minHeight());
        island.columns.clear();
        ticks(1400);
        assertEquals(0, cache.maxHeight());
    }

    @Test void aRoofOpensOnlyAroundThePlayerAndClosesBehindThem() {
        for (int i = -40; i <= 40; i++) for (int j = -40; j <= 40; j++) island.put(i, j, new int[]{0, 63, GREY}, new int[]{70, 71, RED});
        fill();
        assertEquals(63, height(0, 0));
        assertEquals(71, height(20, 0));
        x = 20;
        ticks(3);
        assertEquals(63, height(20, 0));
        assertEquals(71, height(0, 0));
        x = 60;
        ticks(3);
        assertEquals(71, height(20, 0));
    }

    @Test void theNetherIsCutOpenBelowItsRoofAndAnewWhenThePlayerClimbs() {
        island.roof = true;
        for (int i = -300; i <= 400; i++) for (int j = -300; j <= 300; j++)
            island.put(i, j, i > 30 ? new int[][]{{0, 127, RED}} : new int[][]{{0, 30, GREY}, {50, 127, RED}});
        feet = 31;
        fill();
        assertEquals(30, height(-60, 0));
        assertEquals(43, height(60, 0));
        assertTrue(red(pixel(60, 0)) < 0x40, "solid rock is dark");
        feet = 90;
        fill();
        assertEquals(30, height(-60, 0), "a hollow below the cut shows its floor");
        assertEquals(102, height(60, 0));
        feet = 128;
        fill();
        assertEquals(127, height(-60, 0), "above the roof");
    }

    @Test void walkingKeepsWhatStaysAndSendsOnlyTheNewStrip() {
        for (int i = -300; i < 300; i++) for (int j = -300; j < 300; j += 7) island.put(i, j, new int[]{0, 60 + Math.floorMod(i * 7 + j, 9), GREY});
        fill();
        int[] before = new int[40];
        for (int i = 0; i < 40; i++) before[i] = pixel(3 * i - 60, 7);
        int uploads = ((Sheet) cache.surfaceSheet()).uploads;
        for (int step = 1; step <= 200; step++) {
            x = step;
            ticks(1);
        }
        for (int i = 20; i < 40; i++) assertEquals(before[i], pixel(3 * i - 60, 7));
        assertTrue(((Sheet) cache.surfaceSheet()).uploads - uploads < 200 * 24);
        assertEquals(0, cache.work.fullUploads);
        ticks(20);
        TerrainCache fresh = TerrainCache.big(Sheet::new, text -> fail(text));
        for (int i = 0; i < 90; i++) fresh.tick(world, island, x, feet, z, Ground.NONE, Long.MAX_VALUE / 2, 768);
        for (int i = -200; i <= 200; i += 4) assertEquals(HeightRange.level(fresh.surfaceSheet().data()[slotOf(fresh, 200 + i, 5)]) , HeightRange.level(pixel(200 + i, 5)));
    }

    private int slotOf(TerrainCache of, int blockX, int blockZ) {
        int tx = (int) Math.floor(of.textureX(MapProjection.FLAT, 0, 0, blockX, 0, 1, 1)), ty = (int) Math.floor(of.textureY(MapProjection.FLAT, 0, 0, blockZ, 0, 1, 1));
        return (ty & 255) * 256 + (tx & 255);
    }

    @Test void changingTheStyleRecolorsWithoutLookingAtTheWorldAgain() {
        fill();
        ticks(300);
        int angled = pixel(10, 10);
        cache.setDiorama(false);
        ticks(1);
        assertTrue(cache.work.fullUploads == 0);
        ticks(60);
        int flat = pixel(10, 10);
        assertNotEquals(angled, flat);
        assertEquals(angled >>> 24, flat >>> 24);
        cache.setDiorama(true);
        ticks(60);
        assertEquals(angled, pixel(10, 10));
    }

    /** One tick's look in parts, as the frames after it do. */
    private int inParts(int parts) {
        Sheet surface = (Sheet) cache.surfaceSheet(), under = (Sheet) cache.spanSheet();
        cache.tick(world, island, x, feet, z, Ground.NONE, Long.MAX_VALUE / 2, TerrainCache.MOST_SAMPLES, parts);
        int more = 0;
        while (cache.unfinished()) {
            int sent = surface.uploads + under.uploads;
            assertTrue(cache.more());
            more++;
            if (cache.unfinished()) assertEquals(sent, surface.uploads + under.uploads, "sent with the last part only");
        }
        assertFalse(cache.more());
        assertArrayEquals(surface.data, surface.sent);
        assertArrayEquals(under.data, under.sent);
        return more;
    }

    @Test void aLookInPartsSeesAsMuchAndSendsItOnce() {
        fill();
        int before = pixel(10, 10);
        for (int i = 0; i < 300 && pixel(10, 10) == before; i++) {
            if (i == 3) island.put(10, 10, new int[]{0, 90, 0x3355AA});
            int most = cache.work.limit;
            int more = inParts(8);
            if (more > 0) assertEquals(cache.work.limit / 8 * 8, cache.work.samples);
        }
        assertNotEquals(before, pixel(10, 10), "a change is found");
        // On the way everything goes at once, or the edge would show places from the other side.
        x += 9;
        assertEquals(0, inParts(8));
        // A tick that comes before the last part leaves nothing behind.
        ticks(200);
        cache.tick(world, island, x, feet, z, Ground.NONE, Long.MAX_VALUE / 2, TerrainCache.MOST_SAMPLES, 4);
        ticks(1);
        assertFalse(cache.unfinished());
    }

    @Test void quietPlacesCostLess() {
        fill();
        ticks(300);
        assertEquals(3, cache.work.idleTier);
        assertEquals(64, cache.work.samples);
        x = 5;
        ticks(1);
        assertEquals(TerrainCache.MOST_SAMPLES, cache.work.limit);
    }

    @Test void highInTheAirTheMapComesDownToTheGround() {
        float[] look = new float[12];
        fill();
        cache.look(MapProjection.EXPANDED, x, feet, z, 1, 0, 1, look);
        assertEquals(65, look[2], 0.001);
        feet = 90;
        ticks(100);
        cache.look(MapProjection.EXPANDED, x, feet, z, 1, 0, 1, look);
        assertEquals(91, look[2], 0.001);
        feet = 264;
        ticks(100);
        cache.look(MapProjection.EXPANDED, x, feet, z, 1, 0, 1, look);
        assertEquals(105, look[2], 0.1);
        island.empty = true;
        cache.reset();
        fill();
        cache.look(MapProjection.EXPANDED, x, feet, z, 1, 0, 1, look);
        assertEquals(265, look[2], 0.001, "over the void there is no ground to follow");
    }

    @Test void chunksThatArriveLateShowUpWithinASecondEvenWhenThePlayerRests() {
        island.edge = 48;
        fill();
        ticks(300);
        assertEquals(3, cache.work.idleTier);
        assertEquals(0x181820, pixel(60, 40));
        island.edge = 80;
        ticks(15);
        for (int px = 48; px < 80; px += 2) for (int pz = -240; pz <= 240; pz += 8) assertEquals(63, height(px, pz));
        assertEquals(0x181820, pixel(90, 40));
        // Also when they arrive while the map is still being filled, whatever tick that falls on.
        for (int late = 0; late < 90; late += 7) {
            island.edge = 16;
            cache.reset();
            ticks(late);
            island.edge = 80;
            ticks(110);
            for (int px = 16; px < 80; px += 2) for (int pz = -240; pz <= 240; pz += 8) assertEquals(63, height(px, pz));
        }
    }

    @Test void aMapInViewCatchesUpQuicklyAndThenSparesTheTicks() {
        ticks(20);
        for (int i = -250; i <= 250; i += 10) assertEquals(63, height(i, i / 2), "at " + i);
        ticks(1);
        assertTrue(cache.work.limit <= TerrainCache.MOST_SAMPLES);
        TerrainCache beside = TerrainCache.big(Sheet::new, text -> fail(text));
        beside.tick(world, island, x, feet, z, Ground.NONE, TerrainCache.PREWARM_NANOS, TerrainCache.PREWARM_SAMPLES);
        assertEquals(TerrainCache.PREWARM_SAMPLES, beside.work.limit);
    }

    @Test void everySecondPlaceComesFirstAndShowsTheWholeMapThenTheRestCorrectsIt() {
        for (int i = -300; i <= 300; i++) for (int j = -300; j <= 300; j++) island.put(i, j, new int[]{0, 60 + Math.floorMod(i / 2 + 3 * (j / 2), 7), GREY});
        ticks(3);
        // Three ticks of 8192 places are more than the 16129 coarse ones, but much less than all 64009.
        for (int i = -250; i <= 246; i += 2) for (int j = -250; j <= 246; j += 14) assertTrue(height(i, j) >= 60, "seen at " + i + " " + j);
        assertTrue(cache.work.held, "sending is spread");
        ticks(30);
        assertFalse(cache.work.held);
        TerrainCache plain = TerrainCache.big(Sheet::new, text -> fail(text));
        for (int i = 0; i < 400; i++) plain.tick(world, island, x, feet, z, Ground.NONE, Long.MAX_VALUE / 2, 768);
        assertArrayEquals(plain.surfaceSheet().data(), cache.surfaceSheet().data());
        assertArrayEquals(plain.spanSheet().data(), cache.spanSheet().data());
    }

    @Test void preparationTakesLateChunksFirstAndTheNearestOfThemBefore() {
        TerrainCache beside = TerrainCache.big(Sheet::new, text -> fail(text));
        island.edge = -64;
        for (int i = 0; i < 100; i++) beside.tick(world, island, x, feet, z, Ground.NONE, 400000, 192);
        island.edge = 1000;
        for (int i = 0; i < 12; i++) beside.tick(world, island, x, feet, z, Ground.NONE, 400000, 192);
        int near = beside.surfaceSheet().data()[slotOf(beside, 4, 4)], far = beside.surfaceSheet().data()[slotOf(beside, 240, 240)];
        assertEquals(63, HeightRange.level(near) - 2);
        assertEquals(0x181820, far);
    }

    @Test void whatIsNotLoadedLooksDifferentFromTheVoid() {
        x = 990;
        island.empty = true;
        fill();
        assertEquals(0x181820, pixel(1010, 0));
        assertEquals(0x101018, pixel(960, 0));
    }
}

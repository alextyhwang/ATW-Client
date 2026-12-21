package com.atw.optimalzone.render;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;

import static com.atw.optimalzone.render.TrajectoryPreparationParityTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise the real ring cache and sampler with mapped 1.8.9 chunks, without a GL context. */
class MinimapTerrainTest {
    private static final byte SOLID = 1, VOID = 2, UNLOADED = 3;
    private static final int GREY = 0x909090;
    private static TerrainWorld world;

    @BeforeAll static void createWorld() throws Exception {
        Bootstrap.register();
        world = allocate(TerrainWorld.class);
        world.chunks = new Chunk[16];
        for (int i = 0; i < world.chunks.length; i++) {
            Chunk chunk = new Chunk(world, i & 3, i >> 2);
            world.chunks[i] = chunk;
            ExtendedBlockStorage section = new ExtendedBlockStorage(64, false);
            chunk.getBlockStorageArray()[4] = section;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int height = (x < 5 && z < 8) ? 12 : ((x + z + i) / 5) % 3;
                    chunk.getHeightMap()[z * 16 + x] = 65 + height;
                    section.set(x, height, z, (height == 12 ? Blocks.sand : Blocks.stone).getDefaultState());
                }
            }
        }
    }

    @Test void coolShadowsFadeAndDisappearWhenCasterIsRemovedAcrossRingSeam() throws Exception {
        Cache cache = new Cache(true);
        put(cache.target, cache.type, "physicalBaseX", 127);
        for (int x = 0; x <= 4; x++) cache.putSolid(x, 0, 64, GREY);
        int sun = cache.color(4, 0);
        assertTrue(red(sun) > blue(sun));
        cache.clearDirty();
        cache.putSolid(0, 0, 80, GREY);
        int near = cache.color(1, 0);
        assertTrue(red(near) < blue(near));
        assertTrue(red(near) < red(cache.color(2, 0)));
        assertTrue(red(cache.color(2, 0)) < red(cache.color(3, 0)));
        assertTrue(red(cache.color(3, 0)) < red(sun));
        assertEquals(sun, cache.color(4, 0));
        assertEquals(4, field(cache.target, "dirtyCount")); // Three shadows and the height byte.
        cache.putSolid(0, 0, 64, GREY);
        for (int x = 1; x <= 4; x++) assertEquals(sun, cache.color(x, 0));
    }

    @Test void heightsTravelWithTheTextureWithoutPaintingWallsOntoAdjacentGround() throws Exception {
        Cache cache = new Cache(true);
        for (int z = 0; z <= 4; z++) cache.putSolid(0, z, 64, GREY);
        int ground = cache.color(0, 4);
        cache.putSolid(0, 0, 80, 0xE04020);
        assertEquals(81, cache.color(0, 0) >>> 24);
        assertEquals(65, cache.color(0, 1) >>> 24);
        assertEquals(ground, cache.color(0, 2));
        assertEquals(ground, cache.color(0, 3));
        assertEquals(ground, cache.color(0, 4));
        cache.set.invoke(cache.target, 0, 1, VOID, -1, 0);
        assertEquals(0x101018, cache.color(0, 1));
        assertEquals(ground, cache.color(0, 2));
        cache.set.invoke(cache.target, 0, 1, UNLOADED, -1, 0);
        assertEquals(0x181820, cache.color(0, 1));
        assertEquals(ground, cache.color(0, 2));
        cache.putSolid(0, 1, 64, GREY);
        cache.putSolid(0, 0, 64, GREY);
        assertEquals(ground, cache.color(0, 1));
        assertEquals(ground, cache.color(0, 2));
        assertEquals(ground, cache.color(0, 3));
    }

    @Test void nearbyWallsShadeCornersAndInvalidSamplesLeaveBridgesBright() throws Exception {
        Cache cache = new Cache(true);
        cache.putSolid(0, 0, 64, GREY);
        int bridge = cache.color(0, 0);
        cache.set.invoke(cache.target, -1, 0, VOID, -1, 0);
        assertEquals(bridge, cache.color(0, 0));
        cache.putSolid(-1, 0, 65, GREY);
        int edge = cache.color(0, 0);
        cache.putSolid(0, -1, 65, GREY);
        assertTrue(red(cache.color(0, 0)) < red(edge));
        assertTrue(red(edge) < red(bridge));
    }

    @Test void aRoofOpensOnlyAroundThePlayerAndRestoresAtTheDoor() throws Exception {
        TerrainWorld room = allocate(TerrainWorld.class);
        room.chunks = new Chunk[16];
        Chunk chunk = room.chunks[0] = new Chunk(room, 0, 0);
        ExtendedBlockStorage floor = new ExtendedBlockStorage(64, false);
        ExtendedBlockStorage roof = new ExtendedBlockStorage(96, false);
        chunk.getBlockStorageArray()[4] = floor;
        chunk.getBlockStorageArray()[6] = roof;
        for (int x = 0; x < 16; x++) {
            floor.set(x, 0, 0, Blocks.stone.getDefaultState());
            roof.set(x, 4, 0, Blocks.sand.getDefaultState());
            chunk.getHeightMap()[x] = 101;
        }
        int slice = MinimapTerrainManager.indoorSlice(room, 0.25, 65, 0.25);
        assertEquals(66, slice);
        assertEquals(-1, MinimapTerrainManager.indoorSlice(room, 0.25, 101, 0.25));
        assertEquals(-1, MinimapTerrainManager.indoorSlice(room, 0.25, 65, 1.25));
        for (String name : new String[]{"normalCache", "expandedCache"}) {
            Cache cache = new Cache(true, name);
            cache.initialize.invoke(cache.target, room, 0, 0);
            Method update = method(cache.type, "updateCutout", int.class);
            Method sample = method(cache.type, "sampleTerrain", World.class, int.class, int.class, boolean.class);
            sample.invoke(cache.target, room, 0, 0, true);
            assertEquals(101, HeightRange.top(cache.color(0, 0)));
            update.invoke(cache.target, slice);
            cache.sample.invoke(cache.target, room, Long.MAX_VALUE, 225);
            assertEquals(65, HeightRange.top(cache.color(0, 0)));
            int outside = name.equals("normalCache") ? 8 : 6;
            sample.invoke(cache.target, room, outside, 0, true);
            assertEquals(101, HeightRange.top(cache.color(outside, 0)));
            cache.move.invoke(cache.target, 1, 0);
            update.invoke(cache.target, slice);
            cache.sample.invoke(cache.target, room, Long.MAX_VALUE, 32);
            assertEquals(65, HeightRange.top(cache.color(outside, 0)));
            cache.move.invoke(cache.target, 0, 0);
            update.invoke(cache.target, slice);
            cache.sample.invoke(cache.target, room, Long.MAX_VALUE, 32);
            assertEquals(101, HeightRange.top(cache.color(outside, 0)));
            update.invoke(cache.target, -1);
            cache.sample.invoke(cache.target, room, Long.MAX_VALUE, 225);
            assertEquals(101, HeightRange.top(cache.color(0, 0)));
        }
        roof.set(0, 4, 0, Blocks.air.getDefaultState());
        assertEquals(-1, MinimapTerrainManager.indoorSlice(room, 0.25, 65, 0.25));
    }

    @Test void overhangHasAnUndersideAndTracksFloorChangesWithAnUnchangedRoof() throws Exception {
        for (String name : new String[]{"normalCache", "expandedCache"}) {
            TerrainWorld scene = allocate(TerrainWorld.class);
            scene.chunks = new Chunk[16];
            Chunk chunk = scene.chunks[0] = new Chunk(scene, 0, 0);
            ExtendedBlockStorage deck = chunk.getBlockStorageArray()[15] = new ExtendedBlockStorage(240, false);
            ExtendedBlockStorage floor = chunk.getBlockStorageArray()[0] = new ExtendedBlockStorage(0, false);
            deck.set(1, 15, 1, Blocks.sand.getDefaultState());
            deck.set(1, 14, 1, Blocks.stone.getDefaultState());
            chunk.getHeightMap()[17] = 256;
            floor.set(1, 0, 1, Blocks.stone.getDefaultState());
            Cache cache = new Cache(true, name);
            Method sample = method(cache.type, "sampleTerrain", World.class, int.class, int.class, boolean.class);
            int index = (int) cache.index.invoke(cache.target, 1, 1);
            int[] under = (int[]) field(cache.target, "under");
            HeightRange range = (HeightRange) field(cache.target, "heights");
            assertEquals(true, sample.invoke(cache.target, scene, 1, 1, false));
            assertEquals(256, range.max());
            assertEquals(1, range.min());
            assertEquals(254, (under[2 * index] >>> 16) & 255);
            assertEquals(1, under[2 * index] >>> 24);
            int original = under[2 * index];
            cache.clearDirty();
            floor.set(1, 0, 1, Blocks.sand.getDefaultState());
            assertEquals(true, sample.invoke(cache.target, scene, 1, 1, false));
            assertNotEquals(original, under[2 * index]);
            assertEquals(1, field(cache.target, "dirtyCount"));
            assertEquals(false, sample.invoke(cache.target, scene, 1, 1, false));
            floor.set(1, 0, 1, Blocks.air.getDefaultState());
            sample.invoke(cache.target, scene, 1, 1, false);
            assertEquals(254 << 16, under[2 * index]);
            assertNotEquals(0, under[2 * index + 1] & 0xffffff);
            assertEquals(0, under[2 * index + 1] >>> 24);
            assertEquals(254, range.min());
            deck.set(1, 14, 1, Blocks.air.getDefaultState());
            sample.invoke(cache.target, scene, 1, 1, false);
            assertEquals(255 << 16, under[2 * index]);
            assertEquals(255, range.min());
            deck.set(1, 15, 1, Blocks.air.getDefaultState());
            sample.invoke(cache.target, scene, 1, 1, false);
            assertEquals(0, under[2 * index]);
            assertEquals(0, range.min());
            assertEquals(0, range.max());
        }
    }

    @Test void solidPiersStaySolidAndReusedRingCellsLoseTheirOldUnderside() throws Exception {
        TerrainWorld scene = allocate(TerrainWorld.class);
        scene.chunks = new Chunk[16];
        Chunk chunk = scene.chunks[0] = new Chunk(scene, 0, 0);
        ExtendedBlockStorage pier = chunk.getBlockStorageArray()[4] = new ExtendedBlockStorage(64, false);
        ExtendedBlockStorage cap = chunk.getBlockStorageArray()[5] = new ExtendedBlockStorage(80, false);
        for (int y = 0; y < 16; y++) pier.set(1, y, 1, Blocks.stone.getDefaultState());
        cap.set(1, 0, 1, Blocks.stone.getDefaultState());
        chunk.getHeightMap()[17] = 81;
        Cache cache = new Cache(true, "expandedCache");
        Method sample = method(cache.type, "sampleTerrain", World.class, int.class, int.class, boolean.class);
        int index = (int) cache.index.invoke(cache.target, 1, 1);
        int[] under = (int[]) field(cache.target, "under");
        sample.invoke(cache.target, scene, 1, 1, false);
        assertEquals(64 << 16, under[2 * index]);
        assertEquals(64, ((HeightRange) field(cache.target, "heights")).min());
        pier.set(1, 0, 1, Blocks.air.getDefaultState());
        sample.invoke(cache.target, scene, 1, 1, false);
        assertEquals(65 << 16, under[2 * index]);
        cache.move.invoke(cache.target, 100, 0);
        cache.move.invoke(cache.target, 131, 0);
        assertEquals(index, cache.index.invoke(cache.target, 257, 1));
        assertEquals(0, under[2 * index]);
        assertEquals(0, under[2 * index + 1]);
        assertEquals(0, ((HeightRange) field(cache.target, "heights")).max());
    }

    @Test void floatingSnowCoveredCliffAndLowerPlatformBothEndAtActualAir() throws Exception {
        TerrainWorld scene = allocate(TerrainWorld.class);
        scene.chunks = new Chunk[16];
        Chunk chunk = scene.chunks[0] = new Chunk(scene, 0, 0);
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        for (int i = 4; i <= 7; i++) sections[i] = new ExtendedBlockStorage(i << 4, false);
        for (int y = 89; y <= 121; y++) sections[y >> 4].set(1, y & 15, 1, Blocks.stone.getDefaultState());
        sections[7].set(1, 10, 1, Blocks.snow.getDefaultState());
        sections[4].set(1, 1, 1, Blocks.stone.getDefaultState());
        sections[4].set(1, 2, 1, Blocks.stone.getDefaultState());
        chunk.getHeightMap()[17] = 123;
        for (String name : new String[]{"normalCache", "expandedCache"}) {
            Cache cache = new Cache(true, name);
            Method sample = method(cache.type, "sampleTerrain", World.class, int.class, int.class, boolean.class);
            int slot = 2 * (int) cache.index.invoke(cache.target, 1, 1);
            int[] under = (int[]) field(cache.target, "under");
            HeightRange range = (HeightRange) field(cache.target, "heights");
            sample.invoke(cache.target, scene, 1, 1, false);
            assertEquals(123, range.max());
            assertEquals(89, (under[slot] >>> 16) & 255);
            assertEquals(67, under[slot] >>> 24);
            assertEquals(65, under[slot + 1] >>> 24);
            assertEquals(65, range.min());
            int wall = under[slot + 1] & 0xffffff;
            assertNotEquals(0, wall);
            assertNotEquals(cache.color(1, 1) & 0xffffff, wall);
            cache.clearDirty();
            sections[4].set(1, 1, 1, Blocks.air.getDefaultState());
            assertEquals(true, sample.invoke(cache.target, scene, 1, 1, false));
            assertEquals(66, range.min());
            assertEquals(1, field(cache.target, "dirtyCount"));
            sections[4].set(1, 1, 1, Blocks.stone.getDefaultState());
        }
    }

    @Test void singleColumnBridgeWinsAndEqualHeightsKeepTheFirstColour() throws Exception {
        TerrainWorld scene = allocate(TerrainWorld.class);
        scene.chunks = new Chunk[16];
        Chunk chunk = scene.chunks[0] = new Chunk(scene, 0, 0);
        ExtendedBlockStorage section = new ExtendedBlockStorage(80, false);
        chunk.getBlockStorageArray()[5] = section;
        Cache cache = new Cache(false);
        Method sample = method(cache.type, "sampleTerrain", World.class, int.class, int.class, boolean.class);
        // The normal-scale (1,1) footprint covers blocks 1..2 on both axes.
        section.set(2, 10, 2, Blocks.sand.getDefaultState());
        chunk.getHeightMap()[34] = 91;
        sample.invoke(cache.target, scene, 1, 1, false);
        int sand = (91 << 24) | Blocks.sand.getMapColor(Blocks.sand.getDefaultState()).colorValue;
        assertEquals(sand, cache.color(1, 1));
        section.set(1, 9, 1, Blocks.stone.getDefaultState());
        chunk.getHeightMap()[17] = 90;
        sample.invoke(cache.target, scene, 1, 1, false);
        assertEquals(sand, cache.color(1, 1));
        section.set(1, 10, 1, Blocks.stone.getDefaultState());
        chunk.getHeightMap()[17] = 91;
        sample.invoke(cache.target, scene, 1, 1, false);
        int stone = (91 << 24) | Blocks.stone.getMapColor(Blocks.stone.getDefaultState()).colorValue;
        assertEquals(stone, cache.color(1, 1));
        for (Chunk cached : (Chunk[]) field(cache.target, "footprintChunks")) assertNull(cached);
    }

    @Test void movingAcrossTheRingRecomposesTheRetainedEdgeWhenTheNewStripArrives() throws Exception {
        Cache cache = new Cache(true);
        cache.putSolid(-92, 0, 64, GREY);
        cache.putSolid(-91, 0, 64, GREY);
        int before = cache.color(-92, 0);
        cache.clearDirty();
        cache.move.invoke(cache.target, -1, 0);
        assertEquals(before, cache.color(-92, 0));
        assertEquals(0, field(cache.target, "dirtyCount"));
        cache.putSolid(-93, 0, 84, GREY);
        assertTrue(red(cache.color(-92, 0)) < red(before));
        assertTrue(red(cache.color(-91, 0)) < red(before));
        cache.set.invoke(cache.target, -93, 0, UNLOADED, -1, 0);
        assertEquals(before, cache.color(-92, 0));
        assertEquals(before, cache.color(-91, 0));
    }

    @Test void incomingStripAndIntermittentShadowsStayInOneDirtyRectangle() throws Exception {
        Cache cache = new Cache(true);
        for (int z = 0; z < 12; z++) {
            for (int x = -92; x <= -89; x++) cache.putSolid(x, z, 64, GREY);
        }
        cache.clearDirty();
        cache.move.invoke(cache.target, -1, 0);
        for (int z = 0; z < 12; z++) cache.putSolid(-93, z, z % 2 == 0 ? 80 : 64, GREY);
        boolean[] dirty = (boolean[]) field(cache.target, "dirty");
        assertEquals(4 * 12, field(cache.target, "dirtyCount"));
        for (int z = 0; z < 12; z++) {
            for (int x = -93; x <= -90; x++) {
                assertTrue(dirty[(int) cache.index.invoke(cache.target, x, z)]);
            }
        }
        assertEquals(false, field(cache.target, "needsFullUpload"));
    }

    @Test void styleChangesRelightBothMapsInBatchesWithoutResamplingOrFullUploads() throws Exception {
        for (String name : new String[]{"normalCache", "expandedCache"}) {
            Cache cache = new Cache(false, name);
            cache.putSolid(0, 0, 64, GREY);
            int classic = cache.color(0, 0);
            assertEquals(0x41909090, classic);
            cache.clearDirty();
            cache.manager.setDiorama(true);
            assertEquals("diorama", cache.manager.mapStyle());
            Method relight = method(cache.type, "relightCachedTerrain", long.class, int.class);
            relight.invoke(cache.target, Long.MAX_VALUE, 768);
            assertEquals(1536, field(cache.target, "relightCursor"));
            assertEquals(classic, cache.color(0, 0));
            for (int i = 0; i < 43; i++) relight.invoke(cache.target, Long.MAX_VALUE, 768);
            assertNotEquals(classic, cache.color(0, 0));
            assertEquals(1, field(cache.target, "dirtyCount"));
            assertEquals(false, field(cache.target, "needsFullUpload"));
            cache.manager.setDiorama(false);
            for (int i = 0; i < 43; i++) relight.invoke(cache.target, Long.MAX_VALUE, 768);
            assertEquals(classic, cache.color(0, 0));
            cache.manager.reset();
            assertNull(field(cache.target, "world"));
            assertEquals(0x101018, cache.color(0, 0));
        }
    }

    /** Medians are diagnostic, never assertions about the host's speed. */
    @Test void compareSamplingCost() throws Exception {
        Cache[] caches = {new Cache(false), new Cache(true)};
        for (int i = 0; i < 6; i++) {
            for (Cache cache : caches) cache.measure();
        }
        long[][][] runs = new long[2][4][9];
        for (int round = 0; round < 9; round++) {
            for (int pass = 0; pass < 2; pass++) {
                int style = (round + pass) % 2;
                long[] run = caches[style].measure();
                for (int phase = 0; phase < run.length; phase++) runs[style][phase][round] = run[phase];
            }
        }
        for (int style = 0; style < 2; style++) {
            long[][] times = runs[style];
            for (long[] phase : times) Arrays.sort(phase);
            System.out.printf(Locale.ROOT, "Minimap %s 768 samples, median ms/batch: initial=%.4f moving=%.4f warm=%.4f moveCenter=%.4f%n",
                    caches[style].manager.mapStyle(), times[0][4] / 1e6, times[1][4] / 1e6,
                    times[2][4] / 1e6, times[3][4] / 1e6);
        }
    }

    private static int red(int argb) { return (argb >>> 16) & 255; }
    private static int blue(int argb) { return argb & 255; }

    private static final class TerrainWorld extends WorldClient {
        Chunk[] chunks;
        private TerrainWorld() { super(null, null, 0, null, null); }
        @Override public boolean isChunkLoaded(int x, int z, boolean empty) { return true; }
        @Override public Chunk getChunkFromChunkCoords(int x, int z) { return chunks[(z & 3) * 4 + (x & 3)]; }
    }

    private static final class Cache {
        final MinimapTerrainManager manager = new MinimapTerrainManager();
        final int[] pixels = new int[256 * 256];
        final Object target;
        final Class<?> type;
        final Method set, index, initialize, sample, move;

        Cache(boolean diorama) throws Exception { this(diorama, "normalCache"); }

        Cache(boolean diorama, String name) throws Exception {
            manager.setDiorama(diorama);
            target = field(manager, name);
            type = target.getClass();
            put(target, type, "pixels", pixels);
            put(target, type, "under", new int[2 * pixels.length]);
            set = method(type, "setSample", int.class, int.class, byte.class, int.class, int.class);
            index = method(type, "physicalIndex", int.class, int.class);
            initialize = method(type, "initializeForWorld", World.class, int.class, int.class);
            sample = method(type, "sample", World.class, long.class, int.class);
            move = method(type, "moveCenter", int.class, int.class);
            initialize.invoke(target, world, 0, 0);
            put(target, type, "needsFullUpload", false);
        }

        void putSolid(int x, int z, int y, int rgb) throws Exception { set.invoke(target, x, z, SOLID, y, rgb); }
        int color(int x, int z) throws Exception { return pixels[(int) index.invoke(target, x, z)]; }
        void clearDirty() throws Exception {
            Arrays.fill((boolean[]) field(target, "dirty"), false);
            put(target, type, "dirtyCount", 0);
        }

        long[] measure() throws Exception {
            initialize.invoke(target, world, 0, 0);
            long[] times = new long[4];
            for (int phase = 0; phase < 3; phase++) {
                // 45 batches fill the 185x185 normal map. Moving then exposes 185 new samples per batch.
                for (int i = 0; i < 45; i++) {
                    clearDirty();
                    if (phase == 1) {
                        long moveStart = System.nanoTime();
                        move.invoke(target, -i - 1, 0);
                        times[3] += System.nanoTime() - moveStart;
                    }
                    long start = System.nanoTime();
                    long result = (long) sample.invoke(target, world, Long.MAX_VALUE, 768);
                    times[phase] += System.nanoTime() - start;
                    assertEquals(768, (int) result);
                    if (phase == 1) assertEquals(185, result >>> 32);
                    if (phase == 2) assertEquals(0, result >>> 32);
                }
                times[phase] /= 45;
            }
            times[3] /= 45;
            return times;
        }
    }
}

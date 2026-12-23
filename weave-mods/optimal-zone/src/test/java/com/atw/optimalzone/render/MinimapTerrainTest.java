package com.atw.optimalzone.render;

import com.atw.optimalzone.map.Ground;
import com.atw.optimalzone.map.MapSheet;
import com.atw.optimalzone.map.TerrainCache;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.atw.optimalzone.render.TrajectoryPreparationParityTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** How the map reads mapped 1.8.9 chunks, and what that costs, without a GL context. The map itself is tested in map/. */
class MinimapTerrainTest {
    private final LoadedGround ground = new LoadedGround();

    @BeforeAll static void blocks() {
        Bootstrap.register();
    }

    private static TerrainWorld world() throws Exception {
        TerrainWorld world = allocate(TerrainWorld.class);
        world.chunks = new Chunk[16];
        put(world, net.minecraft.world.World.class, "provider", new net.minecraft.world.WorldProviderSurface());
        for (int i = 0; i < 16; i++) world.chunks[i] = new Chunk(world, i & 3, i >> 2);
        return world;
    }

    private static void block(TerrainWorld world, int x, int y, int z, IBlockState state) {
        Chunk chunk = world.getChunkFromChunkCoords(x >> 4, z >> 4);
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        if (sections[y >> 4] == null) sections[y >> 4] = new ExtendedBlockStorage(y & ~15, false);
        sections[y >> 4].set(x & 15, y & 15, z & 15, state);
        if (state != Blocks.air.getDefaultState()) chunk.getHeightMap()[(z & 15) * 16 + (x & 15)] = y + 1;
    }

    @Test void columnsAreReadAcrossSectionsFromTheTopLayerToBedrock() throws Exception {
        TerrainWorld world = world();
        for (int y = 89; y <= 121; y++) block(world, 1, y, 1, Blocks.stone.getDefaultState());
        block(world, 1, 0, 1, Blocks.bedrock.getDefaultState());
        block(world, 1, 65, 1, Blocks.stone.getDefaultState());
        block(world, 1, 66, 1, Blocks.stone.getDefaultState());
        block(world, 1, 255, 1, Blocks.sand.getDefaultState());
        ground.in(world);
        assertEquals(255, ground.top(1, 1));
        assertEquals(255, ground.below(1, Integer.MAX_VALUE, 1));
        assertEquals(255, ground.foot(1, 255, 1));
        assertEquals(121, ground.below(1, 254, 1));
        assertEquals(89, ground.foot(1, 121, 1));
        assertEquals(100, ground.below(1, 100, 1));
        assertEquals(66, ground.below(1, 88, 1));
        assertEquals(65, ground.foot(1, 66, 1));
        assertEquals(0, ground.below(1, 63, 1));
        assertEquals(0, ground.foot(1, 0, 1));
        assertEquals(Ground.NONE, ground.below(2, 255, 1));
        assertEquals(Ground.NONE, ground.top(2, 1));
    }

    @Test void somethingOverheadOpensTheMapAndTheDoorClosesIt() throws Exception {
        TerrainWorld world = world();
        block(world, 0, 64, 0, Blocks.stone.getDefaultState());
        block(world, 0, 100, 0, Blocks.sand.getDefaultState());
        ground.in(world);
        assertEquals(66, TerrainCache.indoors(ground, 0.25, 65, 0.25));
        assertEquals(Ground.NONE, TerrainCache.indoors(ground, 0.25, 101, 0.25));
        assertEquals(Ground.NONE, TerrainCache.indoors(ground, 0.25, 65, 1.25));
        block(world, 0, 100, 0, Blocks.air.getDefaultState());
        assertEquals(Ground.NONE, TerrainCache.indoors(ground, 0.25, 65, 0.25));
    }

    @Test void snowAndCarpetsColorTheGroundTheyLieOn() throws Exception {
        TerrainWorld world = world();
        for (int x = 0; x < 3; x++) block(world, x, 64, 0, Blocks.stone.getDefaultState());
        ground.in(world);
        int stone = ground.color(0, 64, 0);
        world.chunks[0].getBlockStorageArray()[4].set(1, 1, 0, Blocks.snow_layer.getDefaultState());
        world.chunks[0].getBlockStorageArray()[4].set(2, 1, 0, Blocks.carpet.getStateFromMeta(14));
        assertEquals(stone, ground.color(0, 64, 0));
        assertEquals(Blocks.snow_layer.getMapColor(Blocks.snow_layer.getDefaultState()).colorValue, ground.color(1, 64, 0));
        assertEquals(Blocks.carpet.getMapColor(Blocks.carpet.getStateFromMeta(14)).colorValue, ground.color(2, 64, 0));
    }

    /** Medians are diagnostic, never assertions about the host's speed. */
    @Test void compareSamplingCost() throws Exception {
        TerrainWorld world = world();
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) {
            int height = (x & 15) < 5 && (z & 15) < 8 ? 12 : (x + z) / 5 % 3;
            block(world, x, 64 + height, z, (height == 12 ? Blocks.sand : Blocks.stone).getDefaultState());
        }
        ground.in(world);
        long[][][] runs = new long[2][3][9];
        TerrainCache[] caches = {TerrainCache.small(Sheet::new, text -> fail(text)), TerrainCache.small(Sheet::new, text -> fail(text))};
        caches[0].setDiorama(false);
        for (int round = -6; round < 9; round++) for (int style = 0; style < 2; style++) {
            TerrainCache cache = caches[style];
            cache.reset();
            for (int phase = 0; phase < 3; phase++) {
                long all = 0;
                for (int i = 0; i < 45; i++) {
                    cache.tick(world, ground, phase == 1 ? -1.5 * i - 1.5 : 0, 65, 0, Ground.NONE, Long.MAX_VALUE / 2, 768);
                    all += cache.work.prepareNanos + cache.work.sampleNanos;
                    if (phase == 1 && i > 0) assertEquals(768, cache.work.samples);
                }
                if (round >= 0) runs[style][phase][round] = all / 45;
            }
        }
        for (int style = 0; style < 2; style++) {
            for (long[] phase : runs[style]) Arrays.sort(phase);
            System.out.printf(Locale.ROOT, "Minimap %s 768 samples, median ms/tick: initial=%.4f moving=%.4f back=%.4f%n",
                    style == 0 ? "classic" : "diorama", runs[style][0][4] / 1e6, runs[style][1][4] / 1e6, runs[style][2][4] / 1e6);
        }
    }

    private static final class TerrainWorld extends WorldClient {
        Chunk[] chunks;
        private TerrainWorld() { super(null, null, 0, null, null); }
        @Override public boolean isChunkLoaded(int x, int z, boolean empty) { return true; }
        @Override public Chunk getChunkFromChunkCoords(int x, int z) { return chunks[(z & 3) * 4 + (x & 3)]; }
    }

    private static final class Sheet implements MapSheet {
        private final int[] data;
        private Sheet(String name, int width, int height) { data = new int[width * height]; }
        @Override public int[] data() { return data; }
        @Override public void upload(int x, int y, int width, int height) {}
    }
}

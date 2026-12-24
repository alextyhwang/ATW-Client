package com.atw.optimalzone.render;

import com.atw.optimalzone.map.Ground;
import com.atw.optimalzone.map.MapColors;
import com.atw.optimalzone.map.MinimapWater;
import java.util.Arrays;
import net.minecraft.block.Block;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/** The loaded chunks of 1.8.9 as the map reads them, straight from their sections. */
final class LoadedGround implements Ground {
    private static final int FALLBACK_DEPTH = 4;
    private static final int UNKNOWN = 0x5A5A5A;
    /** A place of the map touches four chunks at most. */
    private final int[] chunkXs = new int[4], chunkZs = new int[4];
    private final Chunk[] chunks = new Chunk[4];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** By block state: zero until asked for, then one more than what fills it. */
    private final byte[] matters = new byte[1 << 16];
    private int count;
    private World world;

    LoadedGround in(World world) {
        if (this.world != world) release();
        this.world = world;
        return this;
    }

    @Override public void release() {
        Arrays.fill(chunks, 0, count, null);
        count = 0;
    }

    @Override public int bottom() {
        return 0;
    }

    @Override public boolean roofed(int x, int z) {
        if (world.provider.getDimensionId() != -1) return false;
        IBlockState state = state(chunk(x, z), x, 127, z);
        return state != null && state.getBlock() == Blocks.bedrock;
    }

    @Override public boolean loaded(int x, int z) {
        return chunk(x, z) != null;
    }

    private Chunk chunk(int x, int z) {
        x >>= 4;
        z >>= 4;
        for (int i = 0; i < count; i++) if (chunkXs[i] == x && chunkZs[i] == z) return chunks[i];
        Chunk chunk = world.isChunkLoaded(x, z, false) ? world.getChunkFromChunkCoords(x, z) : null;
        if (count == chunks.length) release();
        chunkXs[count] = x;
        chunkZs[count] = z;
        chunks[count++] = chunk;
        return chunk;
    }

    private static IBlockState state(Chunk chunk, int x, int y, int z) {
        if (chunk == null || y < 0 || y > 255) return null;
        ExtendedBlockStorage section = chunk.getBlockStorageArray()[y >> 4];
        return section == null ? null : section.get(x & 15, y & 15, z & 15);
    }

    private static boolean air(IBlockState state) {
        return state == null || state.getBlock().getMaterial() == Material.air;
    }

    @Override public int top(int x, int z) {
        Chunk chunk = chunk(x, z);
        int from = chunk.getHeightValue(x & 15, z & 15) - 1;
        for (int y = from; y >= Math.max(0, from - FALLBACK_DEPTH); y--) if (!air(state(chunk, x, y, z))) return y;
        return NONE;
    }

    @Override public int below(int x, int y, int z) {
        ExtendedBlockStorage[] sections = chunk(x, z).getBlockStorageArray();
        y = Math.min(y, sections.length * 16 - 1);
        int column = (z & 15) << 4 | x & 15;
        while (y >= 0) {
            ExtendedBlockStorage section = sections[y >> 4];
            if (section == null || section.isEmpty()) {
                y = (y & ~15) - 1;
                continue;
            }
            // 1.8.9 stores packed block states in YZX order, with air at ID 0.
            char[] data = section.getData();
            for (int i = (y & 15) << 8 | column; i >= 0; i -= 256, y--) if (data[i] != 0) return y;
        }
        return NONE;
    }

    @Override public int foot(int x, int y, int z) {
        // Walk a column in place without resolving every block's state.
        ExtendedBlockStorage[] sections = chunk(x, z).getBlockStorageArray();
        int column = (z & 15) << 4 | x & 15;
        for (y--; y >= 0; ) {
            ExtendedBlockStorage section = sections[y >> 4];
            if (section == null || section.isEmpty()) return y + 1;
            char[] data = section.getData();
            for (int i = (y & 15) << 8 | column; i >= 0; i -= 256, y--) if (data[i] == 0) return y + 1;
        }
        return 0;
    }

    @Override public int matter(int x, int y, int z) {
        ExtendedBlockStorage section = y < 0 || y > 255 ? null : chunk(x, z).getBlockStorageArray()[y >> 4];
        if (section == null || section.isEmpty()) return OPEN;
        char id = section.getData()[(y & 15) << 8 | (z & 15) << 4 | x & 15];
        if (id == 0) return OPEN;
        if (matters[id] == 0) matters[id] = (byte) (1 + matter(section.get(x & 15, y & 15, z & 15), pos.set(x, y, z)));
        return matters[id] - 1;
    }

    private int matter(IBlockState state, BlockPos at) {
        Block block = state.getBlock();
        Material material = block.getMaterial();
        if (material.isLiquid()) return LIQUID;
        if (material == Material.leaves) return LEAVES;
        // Half a door does not know whether it is open. Anyone can open one that is not of iron.
        if (block instanceof BlockDoor) return material == Material.iron ? SOLID : OPEN;
        return material == Material.air || block.isPassable(world, at) ? OPEN : SOLID;
    }

    @Override public int color(int x, int y, int z) {
        Chunk chunk = chunk(x, z);
        // Light passes through a layer of snow and a carpet, so the height map ends below them.
        IBlockState above = state(chunk, x, y + 1, z);
        if (above != null && (above.getBlock() == Blocks.snow_layer || above.getBlock() == Blocks.carpet)) return own(above);
        IBlockState state = state(chunk, x, y, z);
        if (state == null) return UNKNOWN;
        Block block = state.getBlock();
        Material material = block.getMaterial();
        // 1.8.9 biome water tints are white; the blue is in the texture.
        if (material == Material.water) return water(chunk, block.colorMultiplier(world, pos.set(x, y, z), 0), x, y, z);
        if (material == Material.grass) return MapColors.grass(block.colorMultiplier(world, pos.set(x, y, z), 0), own(state));
        if (material == Material.leaves || material == Material.plants || material == Material.vine)
            return MapColors.leaves(block.colorMultiplier(world, pos.set(x, y, z), 0), own(state));
        return own(state);
    }

    private static int own(IBlockState state) {
        if (state.getBlock().getMaterial() == Material.lava) return MapColors.LAVA;
        if (state.getBlock() == Blocks.netherrack) return MapColors.NETHERRACK;
        if (state.getBlock() instanceof BlockChest) return MapColors.CHEST;
        MapColor color = state.getBlock().getMapColor(state);
        return color == null || color == MapColor.airColor ? UNKNOWN : color.colorValue;
    }

    private static int water(Chunk chunk, int tint, int x, int y, int z) {
        for (int depth = 1; depth <= MinimapWater.MAX_DEPTH; depth++) {
            IBlockState below = state(chunk, x, y - depth, z);
            if (below == null) break;
            Material material = below.getBlock().getMaterial();
            if (material == Material.water || material == Material.air) continue;
            MapColor floor = below.getBlock().getMapColor(below);
            return MinimapWater.color(tint, depth, floor == null || floor == MapColor.airColor ? -1 : floor.colorValue);
        }
        return MinimapWater.color(tint, MinimapWater.MAX_DEPTH, -1);
    }
}

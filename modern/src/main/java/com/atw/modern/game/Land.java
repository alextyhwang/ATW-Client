package com.atw.modern.game;

import com.atw.optimalzone.map.Ground;
import com.atw.optimalzone.map.MapColors;
import com.atw.optimalzone.map.MinimapWater;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The loaded chunks as the map reads them, straight from their sections. */
public final class Land implements Ground {
    private static final int UNKNOWN = 0x5A5A5A;
    /** A column can start with panes, barriers and the like, which maps leave out. */
    private static final int MOST_CLEAR = 24;

    private enum Kind { GRASS, LEAVES, THIN, OTHER }

    private final Map<Block, Kind> kinds = new IdentityHashMap<>();
    private final Map<BlockState, Integer> matters = new IdentityHashMap<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** A place of the map touches four chunks at most. */
    private final int[] chunkXs = new int[4], chunkZs = new int[4];
    private final LevelChunk[] chunks = new LevelChunk[4];
    private int count, bottom;
    private ClientLevel level;

    /** The world to look at from now on, or null. */
    public Land in(ClientLevel level) {
        if (this.level == level) return this;
        release();
        this.level = level;
        bottom = level == null ? 0 : Mc.bottom();
        return this;
    }

    @Override
    public void release() {
        java.util.Arrays.fill(chunks, 0, count, null);
        count = 0;
    }

    @Override
    public int bottom() {
        return bottom;
    }

    @Override
    public boolean roofed(int x, int z) {
        return level.dimensionType().hasCeiling() && at(x, bottom + 127, z).getBlock() == Blocks.BEDROCK;
    }

    @Override
    public boolean loaded(int x, int z) {
        return chunk(x, z) != null;
    }

    private LevelChunk chunk(int x, int z) {
        x >>= 4;
        z >>= 4;
        for (int i = 0; i < count; i++) if (chunkXs[i] == x && chunkZs[i] == z) return chunks[i];
        LevelChunk chunk = level.getChunkSource().getChunk(x, z, false);
        if (count == chunks.length) release();
        chunkXs[count] = x;
        chunkZs[count] = z;
        chunks[count++] = chunk;
        return chunk;
    }

    private static boolean empty(LevelChunkSection section) {
        //#if MC >= 11800
        return section == null || section.hasOnlyAir();
        //#else
        return section == null || section.isEmpty();
        //#endif
    }

    private BlockState at(int x, int y, int z) {
        LevelChunk chunk = chunk(x, z);
        if (chunk == null) return Blocks.AIR.defaultBlockState();
        LevelChunkSection[] sections = chunk.getSections();
        int index = y - bottom >> 4;
        if (index < 0 || index >= sections.length || empty(sections[index])) return Blocks.AIR.defaultBlockState();
        return sections[index].getBlockState(x & 15, y & 15, z & 15);
    }

    @Override
    public int top(int x, int z) {
        int y = chunk(x, z).getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
        for (int i = 0; i < MOST_CLEAR; i++, y--) {
            y = below(x, y, z);
            if (y == NONE || own(at(x, y, z), x, y, z) != 0) return y;
        }
        return NONE;
    }

    @Override
    public int below(int x, int y, int z) {
        LevelChunkSection[] sections = chunk(x, z).getSections();
        if (y == Integer.MAX_VALUE || y - bottom >= sections.length * 16) y = bottom + sections.length * 16 - 1;
        while (y >= bottom) {
            LevelChunkSection section = sections[y - bottom >> 4];
            if (empty(section)) {
                y = (y & ~15) - 1;
                continue;
            }
            for (int in = y & 15; in >= 0; in--, y--) if (!section.getBlockState(x & 15, in, z & 15).isAir()) return y;
        }
        return NONE;
    }

    @Override
    public int foot(int x, int y, int z) {
        LevelChunkSection[] sections = chunk(x, z).getSections();
        for (y--; y >= bottom; ) {
            LevelChunkSection section = sections[y - bottom >> 4];
            if (empty(section)) return y + 1;
            for (int in = y & 15; in >= 0; in--, y--) if (section.getBlockState(x & 15, in, z & 15).isAir()) return y + 1;
        }
        return bottom;
    }

    @Override
    public int matter(int x, int y, int z) {
        BlockState state = at(x, y, z);
        if (state.isAir()) return OPEN;
        Integer known = matters.get(state);
        if (known == null) matters.put(state, known = matter(state, pos.set(x, y, z)));
        return known;
    }

    private int matter(BlockState state, BlockPos at) {
        if (state.getBlock() instanceof LeavesBlock) return LEAVES;
        // Anyone can open a door that is not of iron.
        if (state.getBlock() instanceof DoorBlock) return state.getBlock() == Blocks.IRON_DOOR ? SOLID : OPEN;
        VoxelShape shape = state.getCollisionShape(level, at);
        // A carpet and a thin layer of snow do not stop anyone.
        if (!shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.2) return SOLID;
        return state.getFluidState().isEmpty() ? OPEN : LIQUID;
    }

    @Override
    public int color(int x, int y, int z) {
        // The height map ends below a layer of snow and a carpet.
        BlockState above = at(x, y + 1, z);
        if (!above.isAir() && kind(above) == Kind.THIN) return known(own(above, x, y + 1, z));
        BlockState state = at(x, y, z);
        if (water(state)) return water(x, y, z);
        int own = known(own(state, x, y, z));
        Kind kind = kind(state);
        return kind == Kind.GRASS ? MapColors.grass(tint(state), own) : kind == Kind.LEAVES ? MapColors.leaves(tint(state), own) : own;
    }

    private Kind kind(BlockState state) {
        Kind kind = kinds.get(state.getBlock());
        if (kind == null) {
            String name = state.getBlock().getDescriptionId();
            kind = name.endsWith("_leaves") || name.endsWith(".vine") || name.endsWith("_grass") || name.endsWith("fern") ? Kind.LEAVES
                    : name.endsWith(".grass_block") ? Kind.GRASS : state.getBlock() == Blocks.SNOW || name.endsWith("_carpet") ? Kind.THIN : Kind.OTHER;
            kinds.put(state.getBlock(), kind);
        }
        return kind;
    }

    /** The biome's color for the block at pos, or white for none. */
    private int tint(BlockState state) {
        //#if MC >= 260100
        var source = Mc.mc().getBlockColors().getTintSource(state, 0);
        return source == null ? 0xFFFFFF : source.colorInWorld(state, level, pos) & 0xFFFFFF;
        //#else
        return Mc.mc().getBlockColors().getColor(state, level, pos, 0) & 0xFFFFFF;
        //#endif
    }

    private int own(BlockState state, int x, int y, int z) {
        if (state.getBlock() == Blocks.LAVA) return MapColors.LAVA;
        if (state.getBlock() == Blocks.NETHERRACK) return MapColors.NETHERRACK;
        // Ores have the color of their stone on Minecraft's maps. These would be spots of their own.
        if (state.getBlock() == Blocks.ANCIENT_DEBRIS) return MapColors.NETHERRACK;
        if (state.getBlock() instanceof ChestBlock) return MapColors.CHEST;
        return Mc.mapColor(state, pos.set(x, y, z));
    }

    private static int known(int color) {
        return color == 0 ? UNKNOWN : color;
    }

    private static boolean water(BlockState state) {
        return !state.getFluidState().isEmpty() && state.getFluidState().is(net.minecraft.tags.FluidTags.WATER);
    }

    private int water(int x, int y, int z) {
        int tint = net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(level, pos.set(x, y, z)) & 0xFFFFFF;
        for (int depth = 1; depth <= MinimapWater.MAX_DEPTH; depth++) {
            BlockState below = at(x, y - depth, z);
            if (below.isAir() || water(below)) continue;
            int floor = own(below, x, y - depth, z);
            return MinimapWater.of(tint, depth, floor == 0 ? -1 : floor);
        }
        return MinimapWater.of(tint, MinimapWater.MAX_DEPTH, -1);
    }
}

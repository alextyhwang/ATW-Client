package com.atw.optimalzone.map;

/** Colors of blocks that Minecraft tints by biome. A tint alone is brighter than the block, whose texture darkens it. */
public final class MapColors {
    private static final int WHITE = 0xFFFFFF;

    private MapColors() {}

    /** @param otherwise the block's color on Minecraft's own maps, for a block that is not tinted */
    public static int grass(int tint, int otherwise) {
        return (tint & WHITE) == WHITE ? otherwise : scale(tint, 208);
    }

    public static int leaves(int tint, int otherwise) {
        return (tint & WHITE) == WHITE ? otherwise : scale(tint, 150);
    }

    static int scale(int rgb, int gain) {
        return (rgb >> 16 & 255) * gain >> 8 << 16 | (rgb >> 8 & 255) * gain >> 8 << 8 | (rgb & 255) * gain >> 8;
    }
}

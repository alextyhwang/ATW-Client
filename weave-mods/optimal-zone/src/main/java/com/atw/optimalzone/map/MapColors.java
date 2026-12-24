package com.atw.optimalzone.map;

/** Colors where Minecraft's own map colors are far from the block: what biomes tint, whose texture darkens the tint, and the Nether's reds. Chests stand out from floors of wood. */
public final class MapColors {
    public static final int LAVA = 0xE8731C, NETHERRACK = 0x6B2F2D, CHEST = 0xE0A030;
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

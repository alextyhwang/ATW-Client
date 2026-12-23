package com.atw.optimalzone.map;

/**
 * Minimap water colour. In 1.8.9 the biome water tint is white almost everywhere because the
 * blue lives in the water texture, so the tint alone paints oceans as pale sand.
 */
public final class MinimapWater {
    /** Default water colour of later Minecraft versions; the biome tint multiplies it. */
    public static final int BASE_RGB = 0x3F76E4;
    /** Deepest column the sampler looks through; deeper water uses this depth. */
    public static final int MAX_DEPTH = 12;
    /** Water at least this deep hides the floor completely. */
    private static final int CLEAR_DEPTH = 5;

    private MinimapWater() {}

    /**
     * @param tint     biome water tint (0xFFFFFF in most biomes)
     * @param depth    water blocks above the floor, 1..MAX_DEPTH
     * @param floorRgb map colour of the floor, or -1 when no floor was found
     */
    public static int color(int tint, int depth, int floorRgb) {
        return of(multiply(BASE_RGB, tint), depth, floorRgb);
    }

    /** The same for later Minecraft versions, whose biomes give the color of the water itself. */
    public static int of(int rgb, int depth, int floorRgb) {
        int clamped = Math.max(1, Math.min(MAX_DEPTH, depth));
        int water = scale(rgb, 256 - clamped * 6);
        if (floorRgb < 0 || clamped >= CLEAR_DEPTH) {
            return water;
        }
        // Shallows show some of the sand or stone below, like clear water seen from above.
        return mix(floorRgb, water, (CLEAR_DEPTH - clamped) * 28);
    }

    private static int multiply(int rgb, int tint) {
        int red = ((rgb >> 16) & 255) * ((tint >> 16) & 255) / 255;
        int green = ((rgb >> 8) & 255) * ((tint >> 8) & 255) / 255;
        int blue = (rgb & 255) * (tint & 255) / 255;
        return red << 16 | green << 8 | blue;
    }

    private static int scale(int rgb, int gain) {
        int red = ((rgb >> 16) & 255) * gain >> 8;
        int green = ((rgb >> 8) & 255) * gain >> 8;
        int blue = (rgb & 255) * gain >> 8;
        return red << 16 | green << 8 | blue;
    }

    /** Blends {@code top} over {@code bottom}; weight is the share of {@code top} in 1/256 units. */
    private static int mix(int top, int bottom, int weight) {
        int keep = 256 - weight;
        int red = (((top >> 16) & 255) * weight + ((bottom >> 16) & 255) * keep) >> 8;
        int green = (((top >> 8) & 255) * weight + ((bottom >> 8) & 255) * keep) >> 8;
        int blue = ((top & 255) * weight + (bottom & 255) * keep) >> 8;
        return red << 16 | green << 8 | blue;
    }
}

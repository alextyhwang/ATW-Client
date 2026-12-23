package com.atw.optimalzone.map;

/** Fixed world-space light over the map's height field. The sun stands in the west, so everything casts its shadow east. */
final class DioramaLighting {
    /** How far a shadow sinks per block it travels, in sixteenths of a block. A tree of six throws one about seven blocks long. */
    private static final double SINK = 14;
    static final int NO_SHADOW = Integer.MIN_VALUE / 2;

    private DioramaLighting() {}

    static int sink(double blocksPerSample) {
        return (int) Math.round(SINK * blocksPerSample);
    }

    /** The height the shadow reaches one sample further east, from the surface and the shadow it stands in. In sixteenths. */
    static int cast(int height, int shadow, int sink) {
        return Math.max(height << 4, shadow) - sink;
    }

    /**
     * Heights in blocks, relative to the place itself; unknown neighbours are level with it.
     *
     * @param depth how deep it lies in shadow, in sixteenths of a block
     */
    static int shade(int rgb, int north, int west, int depth) {
        // The edge of a shadow is soft: it is full only two and a half blocks below its upper end.
        int shadow = Math.min(40, Math.max(0, depth)) * 100 / 40;
        int corner = Math.min(4, Math.max(0, north)) + Math.min(4, Math.max(0, west));
        int rim = Math.min(4, Math.max(0, -north)) + Math.min(4, Math.max(0, -west));
        int shade = Math.max(130, 268 + rim * 4 - corner * 4 - shadow);

        // A little more chroma, warm sun and blue skylight in shadow. Gains are in 1/256 units.
        int red = (rgb >> 16) & 255;
        int green = (rgb >> 8) & 255;
        int blue = rgb & 255;
        int mean = (red + 2 * green + blue) >> 2;
        int cool = shadow / 3 + corner * 2;
        return channel(red, mean, shade + 10 - cool) << 16
                | channel(green, mean, shade) << 8
                | channel(blue, mean, shade - 12 + cool);
    }

    private static int channel(int component, int mean, int gain) {
        int saturated = component + ((component - mean) >> 3);
        return Math.max(0, Math.min(255, (saturated * gain + 128) >> 8));
    }
}

package com.atw.optimalzone.render;

/** Fixed world-space light over the minimap's sampled height field. All inputs are cached. */
final class DioramaLighting {
    private DioramaLighting() {}

    // Heights are relative to the receiving column. Unknown neighbours have zero rise.
    static int shade(int rgb, int north, int west, int west2, int west3, int face, int wallRgb) {
        // Preserve some of the colour of a path running below the cliff.
        if (face > 0) rgb = blendFace(wallRgb, rgb);

        // West light casts a short, fading shadow. Take the strongest caster so
        // a wide roof doesn't stack several copies of the same shadow.
        int shadow = Math.max(shadow(west, 1, 76), Math.max(shadow(west2, 3, 56), shadow(west3, 5, 32)));
        int corner = Math.min(4, Math.max(0, north)) + Math.min(4, Math.max(0, west));
        int rim = Math.min(4, Math.max(0, -north)) + Math.min(4, Math.max(0, -west));
        int shade = Math.max(140, 280 + rim * 4 - corner * 4 - shadow - face * 46);

        // A little more chroma, warm sun and blue skylight in shadow. Gains are in 1/256 units.
        int red = (rgb >> 16) & 255;
        int green = (rgb >> 8) & 255;
        int blue = rgb & 255;
        int mean = (red + 2 * green + blue) >> 2;
        int cool = shadow / 2 + face * 12 + corner * 2;
        return channel(red, mean, shade + 10 - cool) << 16
                | channel(green, mean, shade) << 8
                | channel(blue, mean, shade - 12 + cool);
    }

    private static int shadow(int rise, int threshold, int strength) {
        return Math.min(4, Math.max(0, rise - threshold)) * strength / 4;
    }

    private static int blendFace(int wall, int ground) {
        // 75% cliff, 25% ground. Clear the low bits to keep channels separate.
        return ((wall & 0xFCFCFC) >>> 2) * 3 + ((ground & 0xFCFCFC) >>> 2);
    }

    private static int channel(int component, int mean, int gain) {
        int saturated = component + ((component - mean) >> 3);
        return Math.max(0, Math.min(255, (saturated * gain + 128) >> 8));
    }
}

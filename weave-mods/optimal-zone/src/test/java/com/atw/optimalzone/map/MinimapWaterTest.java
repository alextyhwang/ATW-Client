package com.atw.optimalzone.map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MinimapWaterTest {
    private static final int WHITE_TINT = 0xFFFFFF;
    private static final int SAND = 0xF7E9A3;

    @Test
    void whiteBiomeTintStillGivesBlueWater() {
        int rgb = MinimapWater.color(WHITE_TINT, MinimapWater.MAX_DEPTH, -1);
        assertTrue(blue(rgb) > red(rgb) + 60, () -> Integer.toHexString(rgb));
        assertTrue(blue(rgb) > green(rgb) + 30, () -> Integer.toHexString(rgb));
    }

    @Test
    void deeperWaterIsDarker() {
        int shallow = MinimapWater.color(WHITE_TINT, 6, SAND);
        int deep = MinimapWater.color(WHITE_TINT, MinimapWater.MAX_DEPTH, SAND);
        assertTrue(luma(deep) < luma(shallow));
    }

    @Test
    void shallowWaterShowsTheFloorButStaysBlue() {
        int shallow = MinimapWater.color(WHITE_TINT, 1, SAND);
        int clear = MinimapWater.color(WHITE_TINT, 1, -1);
        assertTrue(red(shallow) > red(clear));
        assertTrue(blue(shallow) > red(shallow), () -> Integer.toHexString(shallow));
    }

    @Test
    void swampTintDarkensTheWater() {
        int plain = MinimapWater.color(WHITE_TINT, 8, -1);
        int swamp = MinimapWater.color(0xE0FFAE, 8, -1);
        assertTrue(blue(swamp) < blue(plain));
    }

    @Test
    void outOfRangeDepthsAreClamped() {
        assertEquals(MinimapWater.color(WHITE_TINT, 1, SAND), MinimapWater.color(WHITE_TINT, 0, SAND));
        assertEquals(MinimapWater.color(WHITE_TINT, MinimapWater.MAX_DEPTH, -1),
                MinimapWater.color(WHITE_TINT, 99, -1));
    }

    @Test
    void newerVersionsGiveTheWaterItsColorThemselves() {
        assertEquals(MinimapWater.color(WHITE_TINT, 4, SAND), MinimapWater.of(MinimapWater.BASE_RGB, 4, SAND));
    }

    private static int red(int rgb) { return (rgb >> 16) & 255; }
    private static int green(int rgb) { return (rgb >> 8) & 255; }
    private static int blue(int rgb) { return rgb & 255; }
    private static int luma(int rgb) { return red(rgb) * 2 + green(rgb) * 5 + blue(rgb); }
}

package com.atw.renderboost.ground;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HolesTest {
    @Test void onlyNotedPicturesHaveNone() {
        Holes holes = new Holes(64, 32);
        holes.note(16, 16, 32, 16);
        assertTrue(holes.none(0.3F, 0.6F));
        assertTrue(holes.none(0.74F, 0.99F));
        assertFalse(holes.none(0.76F, 0.6F));
        assertFalse(holes.none(0.3F, 0.4F));
        for (float out : new float[]{-0.1F, 1, 7, Float.NaN}) assertFalse(holes.none(out, 0.6F));
    }

    /** One of eight pixels shares its place with a neighbor. */
    @Test void aPictureThatFillsNoWholePlaceIsNotNoted() {
        Holes holes = new Holes(64, 32);
        holes.note(0, 0, 8, 8);
        holes.note(8, 0, 16, 16);
        assertFalse(holes.none(0.05F, 0.05F));
        assertFalse(holes.none(0.2F, 0.05F));
    }

    @Test void onePixelToSeeThroughIsAHole() {
        int[] pixels = {0xFF000000, 0xFF123456, 0xFFFFFFFF};
        assertTrue(Holes.whole(pixels));
        pixels[1] = 0xFE123456;
        assertFalse(Holes.whole(pixels));
    }

    @Test void nothingIsKnownBeforeTheFirstTexture() {
        Holes.forget();
        assertFalse(Holes.now().none(0.5F, 0.5F));
    }
}

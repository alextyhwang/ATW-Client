package com.atw.renderboost.ground;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PackedGroundTest {
    private static int[] quad(float x, float y, float z) {
        int[] in = new int[GroundSides.QUAD];
        for (int corner = 0; corner < 4; corner++) {
            in[corner * GroundSides.CORNER] = Float.floatToRawIntBits(x + (corner & 1));
            in[corner * GroundSides.CORNER + 1] = Float.floatToRawIntBits(y);
            in[corner * GroundSides.CORNER + 2] = Float.floatToRawIntBits(z + (corner >> 1));
        }
        return in;
    }

    @Test void onlyPlacesOnTheGridFit() {
        assertTrue(PackedGround.fits(quad(0, 0, 0), 0));
        assertTrue(PackedGround.fits(quad(255, 256, 255), 0), "the last side of a region");
        assertTrue(PackedGround.fits(quad(17.0625F, 70.9375F, 3.5F), 0), "sixteenths");
        assertFalse(PackedGround.fits(quad(17.0123F, 70, 3), 0), "a flower beside the middle of its block");
        assertFalse(PackedGround.fits(quad(-0.0625F, 70, 3), 0));
        assertFalse(PackedGround.fits(quad(Float.NaN, 70, 3), 0));
    }

    /** What the Metal function makes of the 20 bytes is what stood in the 28. */
    @Test void aCornerComesOutAsItWentIn() {
        Random random = new Random(4);
        int corners = 500, from = 56;
        ByteBuffer in = ByteBuffer.allocate(from + corners * 28).order(ByteOrder.nativeOrder()), out = ByteBuffer.allocate(corners * 20).order(ByteOrder.nativeOrder());
        for (int i = 0; i < corners; i++) {
            int at = from + i * 28;
            for (int axis = 0; axis < 3; axis++) in.putFloat(at + axis * 4, i == 0 ? 256 : random.nextInt(256 * 16) / 16F);
            in.putInt(at + 12, random.nextInt()).putFloat(at + 16, random.nextFloat()).putFloat(at + 20, random.nextFloat()).putShort(at + 24, (short) random.nextInt(241)).putShort(at + 26, (short) random.nextInt(241));
        }
        PackedGround.pack(in, from, out, corners);
        for (int i = 0; i < corners; i++) {
            int at = from + i * 28, to = i * 20;
            for (int axis = 0; axis < 3; axis++) assertEquals(in.getFloat(at + axis * 4), (out.getShort(to + axis * 2) & 0xFFFF) * (1F / PackedGround.GRID));
            assertEquals(in.getShort(at + 24), out.get(to + 6) & 0xFF);
            assertEquals(in.getShort(at + 26), out.get(to + 7) & 0xFF);
            for (int word = 0; word < 3; word++) assertEquals(in.getInt(at + 12 + word * 4), out.getInt(to + 8 + word * 4));
        }
    }

    @Test void withoutTheLibraryNothingIsKeptTwice() { assertFalse(PackedGround.WANTED); }
}

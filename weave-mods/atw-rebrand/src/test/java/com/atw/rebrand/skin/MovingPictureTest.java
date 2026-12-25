package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class MovingPictureTest {
    private static final int WIDE = 64, TALL = 48;

    /** Two pictures: in the second, one square is brighter and another shows what lay eight pixels to its left. */
    private static byte[] file(boolean cut) throws IOException {
        BufferedImage picture = new BufferedImage(WIDE, TALL, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < TALL; y++) for (int x = 0; x < WIDE; x++) picture.setRGB(x, y, 0x010101 * (3 * x));
        ByteArrayOutputStream whole = new ByteArrayOutputStream(), change = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        ImageIO.write(picture, "png", whole);       // the reader takes whatever Java can read
        byte[] squares = new byte[12];
        squares[0] = squares[6] = 1;
        change.write(squares);
        change.write(new byte[] {0, -16, 0, 0});     // the ways, in half pixels
        byte[] lasts = new byte[12];
        for (int i = 0; i < 4; i++) lasts[i] = 1;    // the four blocks of brightness of the first square
        change.write(lasts);
        change.write(new byte[] {5, 5, 5, 5});       // 5 steps of 16 are 80, and that is 10 for each pixel
        Deflater deflater = new Deflater();
        deflater.setInput(change.toByteArray());
        deflater.finish();
        byte[] packed = new byte[1000];
        int size = deflater.deflate(packed);
        DataOutputStream to = new DataOutputStream(out);
        to.writeInt(MovingPicture.MARK);
        to.writeFloat(12);
        to.writeUTF("snow");
        for (float each : new float[] {16, 1, 1}) to.writeFloat(each);
        to.writeInt(2);
        to.writeInt(whole.size());
        to.write(whole.toByteArray());
        to.writeInt(cut ? size - 8 : size);
        to.write(packed, 0, cut ? size - 8 : size);
        return out.toByteArray();
    }

    private static int light(MovingPicture picture, int x, int y) { return picture.now[0][y * WIDE + x] & 255; }

    @Test void onlyTheChangedSquaresChangeAndTheRoundCloses() throws IOException {
        MovingPicture picture = new MovingPicture();
        picture.read(file(false));
        assertEquals("snow", picture.air);
        byte[] first = picture.now[0].clone();
        for (int round = 0; round < 3; round++) {
            picture.next();
            assertEquals(1, picture.key);
            assertEquals(3 * 5 + 10, light(picture, 5, 5));
            assertEquals(3 * 28, light(picture, 36, 20), "from eight pixels to the left");
            assertEquals(3 * 20, light(picture, 20, 5), "beside them nothing changes");
            assertTrue(picture.changed[0] && picture.changed[6] && !picture.changed[1]);
            picture.next();
            assertEquals(0, picture.key);
            assertArrayEquals(first, picture.now[0]);
            assertTrue(picture.changed[0] && picture.changed[6] && !picture.changed[1]);
        }
    }

    @Test void partsOfTheWindowAreTheSameAsTheWhole() throws IOException {
        MovingPicture picture = new MovingPicture();
        picture.read(file(false));
        for (int[] window : new int[][] {{64, 48}, {100, 48}, {40, 90}, {171, 101}}) {
            int wide = window[0], tall = window[1];
            int[] parts = new int[wide * tall], whole = new int[wide * tall];
            picture.paint(parts, wide, tall, 0, 0, wide, tall);
            for (int step = 0; step < 2; step++) {
                picture.next();
                for (int i = 0; i < picture.changed.length; i++) if (picture.changed[i]) {
                    int[] part = picture.reach(i % picture.across, i % picture.across, i / picture.across, wide, tall);
                    if (part[2] > part[0] && part[3] > part[1]) picture.paint(parts, wide, tall, part[0], part[1], part[2], part[3]);
                }
                picture.paint(whole, wide, tall, 0, 0, wide, tall);
                assertArrayEquals(whole, parts, wide + " x " + tall);
            }
        }
        int[] same = new int[WIDE * TALL];
        picture.paint(same, WIDE, TALL, 0, 0, WIDE, TALL);
        assertEquals(0xFF000000 | 0x010101 * 30, same[10 * WIDE + 10], "a window as large as the picture gets its very pixels");
    }

    @Test void whatIsNoWholeFileIsRefused() throws IOException {
        assertThrows(IOException.class, () -> new MovingPicture().read(new byte[] {1, 2, 3, 4, 5, 6, 7, 8}));
        assertThrows(IOException.class, () -> { MovingPicture picture = new MovingPicture(); picture.read(file(true)); picture.next(); });
    }
}

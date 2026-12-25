package com.atw.renderboost.ground;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * Which pictures of the block texture have no pixel one can see through. Noted when Minecraft has put a picture into the texture and throws its pixels away.
 * What moves keeps its pixels, is never noted, and counts as having holes: then it is only drawn as before.
 */
public final class Holes {
    /** Pictures are at least this wide, and begin at a multiple of it. A smaller or odd one is not noted. */
    private static final int CELL = 16;
    private static volatile Holes now;
    private final int wide, high;
    /** For each place of the texture. Written while the texture is made, read by those who build ground, who begin after it. */
    private final boolean[] none;

    Holes(int width, int height) {
        wide = width / CELL;
        high = height / CELL;
        none = new boolean[wide * high];
    }

    /** Nothing is known yet: all counts as having holes. */
    private static final Holes UNKNOWN = new Holes(0, 0);

    static Holes now() { Holes is = now; return is == null ? UNKNOWN : is; }

    /** A new block texture is being made. */
    public static void forget() { now = null; }

    /** Before the picture's pixels are thrown away. */
    public static void learn(TextureAtlasSprite picture) {
        try {
            if (picture.getFrameCount() != 1) return;
            int width = picture.getIconWidth(), height = picture.getIconHeight();
            int[] pixels = picture.getFrameTextureData(0)[0];
            float across = picture.getMaxU() - picture.getMinU(), down = picture.getMaxV() - picture.getMinV();
            if (pixels == null || pixels.length < width * height || width <= 0 || height <= 0 || !(across > 0) || !(down > 0) || !whole(pixels)) return;
            // The picture's edges are moved in by a hair, so this is a little more than the size, which is a power of two.
            int allWide = Integer.highestOneBit(Math.round(width / across) + CELL / 2), allHigh = Integer.highestOneBit(Math.round(height / down) + CELL / 2);
            Holes is = now;
            if (is == null || is.wide != allWide / CELL || is.high != allHigh / CELL) now = is = new Holes(allWide, allHigh);
            is.note(picture.getOriginX(), picture.getOriginY(), width, height);
        } catch (RuntimeException other) { /* An odd picture stays unknown. */ }
    }

    static boolean whole(int[] pixels) {
        for (int pixel : pixels) if (pixel >>> 24 != 255) return false;
        return true;
    }

    void note(int x, int y, int width, int height) {
        if ((x | y | width | height) % CELL != 0) return;
        for (int row = y / CELL; row < (y + height) / CELL && row < high; row++) for (int column = x / CELL; column < (x + width) / CELL && column < wide; column++) none[row * wide + column] = true;
    }

    /** Whether the quad's picture has no holes: asked in its middle, since the corners touch the neighbors. */
    boolean none(int[] in, int at) {
        float u = 0, v = 0;
        for (int corner = 0; corner < 4; corner++) {
            u += Float.intBitsToFloat(in[at + corner * GroundSides.CORNER + 4]);
            v += Float.intBitsToFloat(in[at + corner * GroundSides.CORNER + 5]);
        }
        return none(u / 4, v / 4);
    }

    boolean none(float u, float v) {
        int column = (int) (u * wide), row = (int) (v * high);
        return u >= 0 && v >= 0 && column < wide && row < high && none[row * wide + column];
    }
}

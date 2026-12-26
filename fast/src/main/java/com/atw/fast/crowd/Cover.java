package com.atw.fast.crowd;

/** Where a texture has points, looked at once when it is made: a side without any needs no drawing, and through a box that is solid all round nobody sees its far sides. */
public final class Cover {
    /** The shaders and the game leave out what has at most a tenth. */
    private static final int NOTHING = 25;
    public final int width, height;
    /** For each point how many solid ones, and how many that show nothing, lie above and to the left of it. */
    private final int[] solid, empty;

    /** Points as Java's pictures have them, alpha highest. */
    public Cover(int[] argb, int width, int height) {
        this.width = width;
        this.height = height;
        solid = new int[(width + 1) * (height + 1)];
        empty = new int[solid.length];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int alpha = argb[y * width + x] >>> 24, at = (y + 1) * (width + 1) + x + 1, up = at - width - 1;
            solid[at] = solid[at - 1] + solid[up] - solid[up - 1] + (alpha == 255 ? 1 : 0);
            empty[at] = empty[at - 1] + empty[up] - empty[up - 1] + (alpha <= NOTHING ? 1 : 0);
        }
    }

    private boolean all(int[] of, float u0, float v0, float u1, float v1) {
        // A point that is only touched counts too. A side without a width has none.
        int x0 = (int) Math.floor(u0 + 0.001F), y0 = (int) Math.floor(v0 + 0.001F), x1 = (int) Math.ceil(u1 - 0.001F), y1 = (int) Math.ceil(v1 - 0.001F);
        if (x0 < 0 || y0 < 0 || x1 > width || y1 > height) return false;
        if (x1 <= x0 || y1 <= y0) return true;
        int w = width + 1;
        return of[y1 * w + x1] - of[y0 * w + x1] - of[y1 * w + x0] + of[y0 * w + x0] == (x1 - x0) * (y1 - y0);
    }

    /** The whole box shows nothing. The model's texture is that wide and high. */
    public boolean empty(Shape box, float modelWidth, float modelHeight) { return each(empty, box, modelWidth, modelHeight); }
    /** No side of the box has a hole. */
    public boolean solid(Shape box, float modelWidth, float modelHeight) { return each(solid, box, modelWidth, modelHeight); }

    /** The sides without a hole, a bit each in the order of {@link Shape#mesh}. */
    public int solidSides(Shape box, float modelWidth, float modelHeight) { return sides(solid, box, modelWidth, modelHeight); }
    /** The sides that show nothing. */
    public int emptySides(Shape box, float modelWidth, float modelHeight) { return sides(empty, box, modelWidth, modelHeight); }

    private int sides(int[] of, Shape box, float modelWidth, float modelHeight) {
        float x = width / modelWidth, y = height / modelHeight;
        int all = 0;
        for (int side = 0; side < 6; side++) {
            float[] s = box.side(side);
            if (all(of, s[0] * x, s[1] * y, s[2] * x, s[3] * y)) all |= 1 << side;
        }
        return all;
    }

    private boolean each(int[] of, Shape box, float modelWidth, float modelHeight) {
        return sides(of, box, modelWidth, modelHeight) == 63;
    }
}

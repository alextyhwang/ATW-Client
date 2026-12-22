package com.atw.modern.game;

import com.atw.modern.old.Textures;
import java.awt.image.BufferedImage;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * A canvas in memory, painted by the processor. It serves while the game starts, when no renderer is
 * ready yet. The pages draw upright rectangles in window pixels, and that is all it can do.
 */
final class Raster extends Canvas {
    private record Picture(int[] pixels, int width, int height) {}

    private final Map<Object, Picture> pictures = new IdentityHashMap<>();
    final int width, height;
    final int[] pixels;

    Raster(int width, int height) {
        this.width = width;
        this.height = height;
        pixels = new int[width * height];
    }

    // The pages scale the game's units to window pixels first. Here everything is in pixels already.
    @Override
    public void push() {}

    @Override
    public void pop() {}

    @Override
    public void scale(double x, double y) {}

    @Override
    public void draw(Batch batch, Object id) {
        Picture picture = id == null ? null : picture(id);
        if (id != null && picture == null) return;
        // Corners go left top, left bottom, right bottom, right top.
        for (int i = 0; i + 3 < batch.corners; i += 4) rectangle(batch, i, picture);
    }

    private Picture picture(Object id) {
        return pictures.computeIfAbsent(id, name -> {
            BufferedImage image = Textures.image(name);
            return image == null ? null : new Picture(image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()), image.getWidth(), image.getHeight());
        });
    }

    private void rectangle(Batch batch, int i, Picture picture) {
        float left = batch.at[4 * i], top = batch.at[4 * i + 1], right = batch.at[4 * i + 8], bottom = batch.at[4 * i + 9];
        int x1 = Math.max(0, (int) Math.ceil(left - 0.5f)), y1 = Math.max(0, (int) Math.ceil(top - 0.5f)), x2 = Math.min(width, (int) Math.ceil(right - 0.5f)), y2 = Math.min(height, (int) Math.ceil(bottom - 0.5f));
        if (x2 <= x1 || y2 <= y1) return;
        int a = batch.colors[i], d = batch.colors[i + 1], c = batch.colors[i + 2], b = batch.colors[i + 3];
        float u = batch.at[4 * i + 2], v = batch.at[4 * i + 3], du = batch.at[4 * i + 10] - u, dv = batch.at[4 * i + 11] - v;
        boolean flat = a == b && b == c && c == d, across = a != b || d != c;
        for (int y = y1; y < y2; y++) {
            float down = (y + 0.5f - top) / (bottom - top);
            int from = flat ? a : mix(a, d, down), to = across ? mix(b, c, down) : from, at = y * width + x1;
            int row = picture == null ? 0 : Math.max(0, Math.min(picture.height - 1, (int) ((v + dv * down) * picture.height))) * picture.width;
            for (int x = x1; x < x2; x++, at++) {
                float along = (x + 0.5f - left) / (right - left);
                int color = across ? mix(from, to, along) : from;
                if (picture != null) color = times(picture.pixels[row + Math.max(0, Math.min(picture.width - 1, (int) ((u + du * along) * picture.width)))], color);
                int alpha = color >>> 24;
                if (alpha == 255) pixels[at] = color;
                else if (alpha != 0) pixels[at] = 0xFF000000 | mix(pixels[at], color, alpha / 255f) & 0xFFFFFF;
            }
        }
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int from = a >>> shift & 255, to = b >>> shift & 255;
            out |= (int) (from + (to - from) * t + 0.5f) << shift;
        }
        return out;
    }

    private static int times(int a, int b) {
        if (b == -1) return a;
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) out |= ((a >>> shift & 255) * (b >>> shift & 255) + 127) / 255 << shift;
        return out;
    }
}

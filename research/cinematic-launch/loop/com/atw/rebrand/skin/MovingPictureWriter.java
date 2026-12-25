package com.atw.rebrand.skin;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.stream.IntStream;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;

/** FIRST.jpg OUT SECONDS AIR PICTURES BASE SLOPE COLOR CHANGE: raw pictures, blue green red, on the standard input become a moving picture. The first of them is FIRST. */
public final class MovingPictureWriter extends MovingPicture {
    private static final int FAR = 24;
    private int[] wayX, wayY;

    public static void main(String[] a) throws IOException {
        new MovingPictureWriter().write(Path.of(a[0]), Path.of(a[1]), Float.parseFloat(a[2]), a[3], Integer.parseInt(a[4]), Float.parseFloat(a[5]), Float.parseFloat(a[6]), Float.parseFloat(a[7]), Float.parseFloat(a[8]));
    }

    private void write(Path first, Path to, float seconds, String air, int pictures, float base, float slope, float color, float change) throws IOException {
        byte[] whole = Files.readAllBytes(first);
        BufferedImage picture = ImageIO.read(new ByteArrayInputStream(whole));
        begin(picture);
        steps = steps(base, slope, color);
        wayX = new int[across * down];
        wayY = new int[across * down];
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(to)))) {
            out.writeInt(MARK);
            out.writeFloat(seconds);
            out.writeUTF(air);
            out.writeFloat(base);
            out.writeFloat(slope);
            out.writeFloat(color);
            out.writeInt(pictures);
            out.writeInt(whole.length);
            out.write(whole);
            byte[] bytes = new byte[width * height * 3];
            int[] rgb = new int[width * height];
            InputStream in = new BufferedInputStream(System.in, 1 << 20);
            double off = 0;
            long squares = 0;
            for (int k = 0; k < pictures; k++) {
                if (in.readNBytes(bytes, 0, bytes.length) < bytes.length) throw new EOFException("Only " + k + " pictures");
                if (k == 0) continue;
                IntStream.range(0, height).parallel().forEach(y -> { for (int i = y * width; i < (y + 1) * width; i++) rgb[i] = (bytes[3 * i + 2] & 255) << 16 | (bytes[3 * i + 1] & 255) << 8 | bytes[3 * i] & 255; });
                byte[][] wanted = new byte[3][];
                split(rgb, wanted);
                byte[] packed = squeeze(step(wanted, change));
                for (boolean each : changed) if (each) squares++;
                out.writeInt(packed.length);
                out.write(packed);
                long sum = 0;
                for (int i = 0; i < now[0].length; i++) { int d = (now[0][i] & 255) - (wanted[0][i] & 255); sum += d * d; }
                off += sum / (double) now[0].length;
            }
            System.out.printf("%s: %d pictures, %.0f %% of the squares each, %.1f dB%n", to.getFileName(), pictures, 100.0 * squares / (pictures - 1) / changed.length, 10 * Math.log10(255 * 255 / (off / (pictures - 1))));
        }
        System.out.println(Files.size(to) / 1024 + " KB with the first picture of " + whole.length / 1024);
    }

    private byte[] step(byte[][] wanted, float change) {
        settle();
        int tiles = across * down;
        IntStream.range(0, tiles).parallel().forEach(tile -> changed[tile] = differs(wanted, tile % across * TILE, tile / across * TILE, change));
        IntStream.range(0, down).parallel().forEach(row -> { for (int column = 0; column < across; column++) if (changed[row * across + column]) search(wanted[0], row * across + column, column > 0 && changed[row * across + column - 1]); });
        int count = 0;
        int[] list = new int[tiles];
        for (int tile = 0; tile < tiles; tile++) if (changed[tile]) list[count++] = tile;
        int n = count;
        byte[] kept = new byte[64 * 6 * n], lasts = new byte[6 * n];
        IntStream.range(0, n).parallel().forEach(i -> {
            int x = list[i] % across * TILE, y = list[i] / across * TILE;
            move(x, y, wayX[list[i]], wayY[list[i]]);
            float[] left = new float[64], waves = new float[64];
            for (int block = 0; block < 6; block++) {
                int plane = Math.max(0, block - 3), wide = plane == 0 ? width : width / 2, number = block < 4 ? 4 * i + block : block * n + i;
                int at = plane == 0 ? (y + (block >> 1) * 8) * wide + x + (block & 1) * 8 : y / 2 * wide + x / 2;
                for (int row = 0; row < 8; row++) for (int k = 0; k < 8; k++) left[8 * row + k] = (wanted[plane][at + row * wide + k] & 255) - (now[plane][at + row * wide + k] & 255);
                waves(left, waves, 0);
                int last = 0;
                for (int place = 0; place < 64; place++) {
                    float value = waves[ORDER[place]] / steps[(plane == 0 ? 0 : 64) + ORDER[place]], size = Math.abs(value);
                    int whole = (int) (size + (place == 0 ? 0.45f : 0.34f));
                    whole = Math.min(127, whole);
                    kept[64 * number + place] = (byte) (value < 0 ? -whole : whole);
                    if (whole != 0) last = place + 1;
                }
                lasts[number] = (byte) last;
                if (last == 0) continue;
                float[] back = new float[64];
                for (int place = 0; place < last; place++) back[ORDER[place]] = kept[64 * number + place] * steps[(plane == 0 ? 0 : 64) + ORDER[place]];
                add(back, 0, last == 1, block, x, y);
            }
        });
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (boolean each : changed) out.write(each ? 1 : 0);
        for (int i = 0; i < n; i++) out.write(wayX[list[i]]);
        for (int i = 0; i < n; i++) out.write(wayY[list[i]]);
        out.writeBytes(lasts);
        for (int place = 0; place < 64; place++) for (int i = 0; i < 6 * n; i++) if (lasts[i] > place) out.write(kept[64 * i + place]);
        return out.toByteArray();
    }

    /** Whether the middle of any 4 x 4 pixels has another brightness or color than what is shown. Noise alone does not count. */
    private boolean differs(byte[][] wanted, int x, int y, float change) {
        for (int plane = 0; plane < 3; plane++) {
            int wide = plane == 0 ? width : width / 2, side = plane == 0 ? TILE : TILE / 2, left = plane == 0 ? x : x / 2, top = plane == 0 ? y : y / 2;
            for (int cy = 0; cy < side; cy += 4) for (int cx = 0; cx < side; cx += 4) {
                int sum = 0;
                for (int row = 0; row < 4; row++) for (int k = 0; k < 4; k++) { int at = (top + cy + row) * wide + left + cx + k; sum += (wanted[plane][at] & 255) - (now[plane][at] & 255); }
                if (Math.abs(sum) > 16 * change) return true;
            }
        }
        return false;
    }

    private void search(byte[] wanted, int tile, boolean besideIt) {
        int x = tile % across * TILE, y = tile / across * TILE, side = besideIt ? tile - 1 : tile, bx = 0, by = 0;
        int hintX = wayX[side], hintY = wayY[side];
        float best = cost(wanted, x, y, 0, 0, hintX, hintY) - 40;
        int[][] starts = {{wayX[tile], wayY[tile]}, {hintX, hintY}};
        for (int[] s : starts) { float c = cost(wanted, x, y, s[0], s[1], hintX, hintY); if (c < best) { best = c; bx = s[0]; by = s[1]; } }
        for (int step = 8; step >= 1; step /= 2) for (boolean found = true; found; ) {
            found = false;
            int fromX = bx, fromY = by;
            for (int dy = -step; dy <= step; dy += step) for (int dx = -step; dx <= step; dx += step) {
                int tx = fromX + dx, ty = fromY + dy;
                if (dx == 0 && dy == 0 || Math.abs(tx) > FAR || Math.abs(ty) > FAR) continue;
                float c = cost(wanted, x, y, tx, ty, hintX, hintY);
                if (c < best) { best = c; bx = tx; by = ty; found = true; }
            }
        }
        wayX[tile] = bx;
        wayY[tile] = by;
    }

    private float cost(byte[] wanted, int x, int y, int byX, int byY, int hintX, int hintY) {
        int fromX = 2 * x + byX, fromY = 2 * y + byY, left = fromX >> 1, top = fromY >> 1, u = fromX & 1, v = fromY & 1, sum = 0;
        byte[] from = before[0];
        for (int row = 0; row < TILE; row++) {
            int a = Math.max(0, Math.min(height - 1, top + row)) * width, b = Math.max(0, Math.min(height - 1, top + row + v)) * width;
            for (int i = 0; i < TILE; i++) {
                int p = Math.max(0, Math.min(width - 1, left + i)), q = Math.max(0, Math.min(width - 1, left + i + u));
                int value = (from[a + p] & 255) + (from[a + q] & 255) + (from[b + p] & 255) + (from[b + q] & 255) + 2 >> 2;
                sum += Math.abs(value - (wanted[(y + row) * width + x + i] & 255));
            }
        }
        return sum + 12 * (Math.min(6, Math.abs(byX - hintX)) + Math.min(6, Math.abs(byY - hintY)));
    }

    private static byte[] squeeze(byte[] from) {
        Deflater deflater = new Deflater(9);
        deflater.setInput(from);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[1 << 16];
        while (!deflater.finished()) out.write(part, 0, deflater.deflate(part));
        deflater.end();
        return out.toByteArray();
    }
}

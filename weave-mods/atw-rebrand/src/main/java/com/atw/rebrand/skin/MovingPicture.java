package com.atw.rebrand.skin;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import javax.imageio.ImageIO;

/**
 * A picture in which only some things move, as a file (docs/MOTION.md, "The menu in motion"): the whole picture once, then for each later one the squares
 * of 16 x 16 pixels that changed. Uses no class of the game. research/cinematic-launch/loop has the writer, which builds on this one.
 */
class MovingPicture {
    static final int MARK = 0x4154574C, TILE = 16;
    /** Coefficients from the coarse ones to the fine ones, as in JPEG. */
    static final int[] ORDER = order();
    private static final float[] WAVE = wave();

    int width, height, keys, across, down;
    /** How long all pictures take, and what else is in the air: snow, specks or sparks. */
    float seconds;
    String air;
    /** Brightness, then the two colors at half the size. {@link #before} is the same one picture ago. */
    final byte[][] now = new byte[3][], before = new byte[3][];
    private final byte[][] first = new byte[3][];
    /** The picture that is there, and which squares it changed. */
    int key;
    boolean[] changed;
    /** The squares that change at some time, for the step from the last picture to the first. */
    private boolean[] ever;
    float[] steps;
    private byte[][] packed;
    private final Inflater inflater = new Inflater();
    private byte[] raw = new byte[1 << 20];

    MovingPicture() {}

    MovingPicture(Path file) throws IOException { read(Files.readAllBytes(file)); }

    void read(byte[] file) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(file));
        if (in.readInt() != MARK) throw new IOException("Not a moving picture");
        seconds = in.readFloat();
        air = in.readUTF();
        steps = steps(in.readFloat(), in.readFloat(), in.readFloat());
        packed = new byte[in.readInt()][];
        byte[] whole = in.readNBytes(in.readInt());
        BufferedImage picture = ImageIO.read(new ByteArrayInputStream(whole));
        if (picture == null) throw new IOException("The first picture cannot be read");
        begin(picture);
        for (int i = 1; i < keys; i++) {
            packed[i] = in.readNBytes(in.readInt());
            unpack(packed[i], across * down);
            for (int tile = 0; tile < ever.length; tile++) ever[tile] |= raw[tile] != 0;
        }
    }

    /** Takes over a whole picture as the first. */
    void begin(BufferedImage picture) {
        width = picture.getWidth();
        height = picture.getHeight();
        if (width % TILE != 0 || height % TILE != 0) throw new IllegalArgumentException("The sides must be multiples of 16");
        across = width / TILE;
        down = height / TILE;
        keys = packed == null ? 0 : packed.length;
        changed = new boolean[across * down];
        ever = new boolean[across * down];
        split(picture.getRGB(0, 0, width, height, null, 0, width), now);
        for (int plane = 0; plane < 3; plane++) {
            first[plane] = now[plane].clone();
            before[plane] = now[plane].clone();
        }
    }

    /** Colors as brightness and two differences, the way JPEG does it. */
    void split(int[] rgb, byte[][] to) {
        int half = width / 2;
        to[0] = new byte[width * height];
        to[1] = new byte[half * height / 2];
        to[2] = new byte[half * height / 2];
        for (int y = 0; y < height; y += 2) for (int x = 0; x < width; x += 2) {
            int red = 0, green = 0, blue = 0;
            for (int k = 0; k < 4; k++) {
                int at = (y + (k >> 1)) * width + x + (k & 1), c = rgb[at], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                to[0][at] = (byte) Math.round(0.299f * r + 0.587f * g + 0.114f * b);
                red += r;
                green += g;
                blue += b;
            }
            int at = y / 2 * half + x / 2;
            to[1][at] = clamp(128 + (-0.168736f * red - 0.331264f * green + 0.5f * blue) / 4);
            to[2][at] = clamp(128 + (0.5f * red - 0.418688f * green - 0.081312f * blue) / 4);
        }
    }

    /** Goes on to the next picture, after the last one to the first. */
    void next() throws IOException {
        settle();
        if (++key >= keys) {
            key = 0;
            for (int plane = 0; plane < 3; plane++) System.arraycopy(first[plane], 0, now[plane], 0, now[plane].length);
            System.arraycopy(ever, 0, changed, 0, ever.length);
            return;
        }
        int size = unpack(packed[key], Integer.MAX_VALUE), tiles = across * down, count = 0;
        for (int i = 0; i < tiles; i++) if (changed[i] = raw[i] != 0) count++;
        int xs = tiles, ys = xs + count, lasts = ys + count, values = lasts + 6 * count;
        if (values > size) throw new IOException("A picture is cut off");
        // The value of each place in all blocks, then of the next place.
        float[] blocks = new float[64 * 6 * count];
        int most = 0;
        for (int i = 0; i < 6 * count; i++) most = Math.max(most, raw[lasts + i]);
        for (int place = 0, at = values; place < most; place++) for (int i = 0; i < 6 * count; i++) if (raw[lasts + i] > place) {
            if (at >= size) throw new IOException("A picture is cut off");
            blocks[64 * i + ORDER[place]] = raw[at++] * steps[64 * (i < 4 * count ? 0 : 1) + ORDER[place]];
        }
        for (int tile = 0, i = 0; tile < tiles; tile++) if (changed[tile]) {
            int x = tile % across * TILE, y = tile / across * TILE;
            move(x, y, raw[xs + i], raw[ys + i]);
            for (int block = 0; block < 6; block++) {
                int number = block < 4 ? 4 * i + block : block * count + i;
                if (raw[lasts + number] > 0) add(blocks, 64 * number, raw[lasts + number] == 1, block, x, y);
            }
            i++;
        }
    }

    /** Before a new picture: the one before is what is there now. */
    void settle() {
        for (int tile = 0; tile < changed.length; tile++) if (changed[tile]) {
            int x = tile % across * TILE, y = tile / across * TILE;
            for (int row = 0; row < TILE; row++) System.arraycopy(now[0], (y + row) * width + x, before[0], (y + row) * width + x, TILE);
            for (int plane = 1; plane < 3; plane++) for (int row = 0; row < TILE / 2; row++) {
                int at = (y / 2 + row) * width / 2 + x / 2;
                System.arraycopy(now[plane], at, before[plane], at, TILE / 2);
            }
        }
    }

    /** Fills a square from the picture before, moved by half pixels. */
    void move(int x, int y, int byX, int byY) {
        copy(0, width, height, x, y, TILE, 2 * x + byX, 2 * y + byY, 2);
        for (int plane = 1; plane < 3; plane++) copy(plane, width / 2, height / 2, x / 2, y / 2, TILE / 2, 2 * x + byX, 2 * y + byY, 4);
    }

    private void copy(int plane, int wide, int tall, int x, int y, int side, int fromX, int fromY, int parts) {
        byte[] from = before[plane], to = now[plane];
        int left = Math.floorDiv(fromX, parts), top = Math.floorDiv(fromY, parts), u = fromX - left * parts, v = fromY - top * parts;
        if (u == 0 && v == 0 && left >= 0 && top >= 0 && left + side <= wide && top + side <= tall) {
            for (int row = 0; row < side; row++) System.arraycopy(from, (top + row) * wide + left, to, (y + row) * wide + x, side);
            return;
        }
        int all = parts * parts;
        for (int row = 0; row < side; row++) {
            int a = Math.max(0, Math.min(tall - 1, top + row)) * wide, b = Math.max(0, Math.min(tall - 1, top + row + 1)) * wide;
            for (int i = 0; i < side; i++) {
                int p = Math.max(0, Math.min(wide - 1, left + i)), q = Math.max(0, Math.min(wide - 1, left + i + 1));
                int sum = (parts - v) * ((parts - u) * (from[a + p] & 255) + u * (from[a + q] & 255)) + v * ((parts - u) * (from[b + p] & 255) + u * (from[b + q] & 255));
                to[(y + row) * wide + x + i] = (byte) ((sum + all / 2) / all);
            }
        }
    }

    /** Adds what is still missing to one of the six blocks of a square: four of brightness, one of each color. */
    void add(float[] blocks, int from, boolean flat, int block, int x, int y) {
        int plane = Math.max(0, block - 3), wide = plane == 0 ? width : width / 2;
        int at = plane == 0 ? (y + (block >> 1) * 8) * wide + x + (block & 1) * 8 : y / 2 * wide + x / 2;
        if (flat) {
            float all = blocks[from] / 8;
            for (int row = 0; row < 8; row++) for (int i = 0; i < 8; i++) now[plane][at + row * wide + i] = clamp((now[plane][at + row * wide + i] & 255) + all);
            return;
        }
        float[] half = new float[64];
        for (int row = 0; row < 8; row++) for (int k = 0; k < 8; k++) {
            float value = blocks[from + 8 * row + k];
            if (value != 0) for (int i = 0; i < 8; i++) half[8 * row + i] += value * WAVE[8 * k + i];
        }
        for (int i = 0; i < 8; i++) for (int row = 0; row < 8; row++) {
            float value = 0;
            for (int k = 0; k < 8; k++) value += half[8 * k + i] * WAVE[8 * k + row];
            int to = at + row * wide + i;
            now[plane][to] = clamp((now[plane][to] & 255) + value);
        }
    }

    /** The way there, for the writer. */
    static void waves(float[] in, float[] out, int to) {
        float[] half = new float[64];
        for (int row = 0; row < 8; row++) for (int k = 0; k < 8; k++) for (int i = 0; i < 8; i++) half[8 * row + k] += in[8 * row + i] * WAVE[8 * k + i];
        for (int k = 0; k < 8; k++) for (int j = 0; j < 8; j++) {
            float value = 0;
            for (int row = 0; row < 8; row++) value += half[8 * row + j] * WAVE[8 * k + row];
            out[to + 8 * k + j] = value;
        }
    }

    /**
     * Paints a part of a window that this picture covers without stretching. The part has the edges left, top, right and bottom.
     */
    void paint(int[] argb, int wide, int tall, int left, int top, int right, int bottom) {
        double scale = Math.max(wide / (double) width, tall / (double) height), step = 1 / scale, shiftX = width / 2.0 - wide / 2.0 * step, shiftY = height / 2.0 - tall / 2.0 * step;
        int count = right - left, half = width / 2, halfTall = height / 2;
        int[] p = new int[count], pf = new int[count], c = new int[count], cf = new int[count];
        for (int i = 0; i < count; i++) {
            double at = (left + i + 0.5) * step + shiftX - 0.5;
            place(at, width, i, p, pf);
            place((at - 0.5) / 2, half, i, c, cf);
        }
        int[] q = new int[1], qf = new int[1], d = new int[1], df = new int[1];
        for (int y = top; y < bottom; y++) {
            double at = (y + 0.5) * step + shiftY - 0.5;
            place(at, height, 0, q, qf);
            place((at - 0.5) / 2, halfTall, 0, d, df);
            int a = q[0] * width, b = a + (qf[0] > 0 ? width : 0), v = qf[0], e = d[0] * half, f = e + (df[0] > 0 ? half : 0), w = df[0], out = y * wide + left;
            byte[] light = now[0], blue = now[1], red = now[2];
            if (step == 1 && v == 0 && count > 0 && pf[0] == 0) {
                for (int i = 0; i < count; i++) {
                    int k = c[i], t = cf[i] >> 6, k2 = t > 0 ? k + 1 : k, s = w >> 6;
                    int cb = (4 - s) * ((4 - t) * (blue[e + k] & 255) + t * (blue[e + k2] & 255)) + s * ((4 - t) * (blue[f + k] & 255) + t * (blue[f + k2] & 255)) - 2048;
                    int cr = (4 - s) * ((4 - t) * (red[e + k] & 255) + t * (red[e + k2] & 255)) + s * ((4 - t) * (red[f + k] & 255) + t * (red[f + k2] & 255)) - 2048;
                    int value = ((light[a + p[i]] & 255) << 12) + 2048, r = value + 359 * cr >> 12, g = value - 88 * cb - 183 * cr >> 12, bl = value + 454 * cb >> 12;
                    if (((r | g | bl) & ~255) != 0) {
                        r = r < 0 ? 0 : Math.min(r, 255);
                        g = g < 0 ? 0 : Math.min(g, 255);
                        bl = bl < 0 ? 0 : Math.min(bl, 255);
                    }
                    argb[out + i] = 0xFF000000 | r << 16 | g << 8 | bl;
                }
                continue;
            }
            for (int i = 0; i < count; i++) {
                int x = p[i], u = pf[i], value;
                if (u == 0 && v == 0) value = (light[a + x] & 255) << 8;
                else {
                    int x2 = u > 0 ? x + 1 : x;
                    value = ((256 - v) * ((256 - u) * (light[a + x] & 255) + u * (light[a + x2] & 255)) + v * ((256 - u) * (light[b + x] & 255) + u * (light[b + x2] & 255))) >> 8;
                }
                int k = c[i], t = cf[i], k2 = t > 0 ? k + 1 : k, one = (256 - w) * (256 - t), two = (256 - w) * t, three = w * (256 - t), four = w * t;
                int cb = (one * (blue[e + k] & 255) + two * (blue[e + k2] & 255) + three * (blue[f + k] & 255) + four * (blue[f + k2] & 255) >> 8) - 32768;
                int cr = (one * (red[e + k] & 255) + two * (red[e + k2] & 255) + three * (red[f + k] & 255) + four * (red[f + k2] & 255) >> 8) - 32768;
                int r = value + (359 * cr >> 8) + 128 >> 8, g = value - (88 * cb + 183 * cr >> 8) + 128 >> 8, bl = value + (454 * cb >> 8) + 128 >> 8;
                argb[out + i] = 0xFF000000 | (r < 0 ? 0 : Math.min(r, 255)) << 16 | (g < 0 ? 0 : Math.min(g, 255)) << 8 | (bl < 0 ? 0 : Math.min(bl, 255));
            }
        }
    }

    private static void place(double at, int size, int i, int[] whole, int[] part) {
        at = Math.max(0, Math.min(size - 1, at));
        int fine = (int) Math.round(at * 256);
        whole[i] = Math.min(size - 1, fine >> 8);
        part[i] = whole[i] == size - 1 ? 0 : fine & 255;
    }

    /** The edges, in a window, of what the squares of these columns and row can reach: left, top, right, bottom. */
    int[] reach(int fromColumn, int toColumn, int row, int wide, int tall) {
        double scale = Math.max(wide / (double) width, tall / (double) height), left = wide / 2.0 - width / 2.0 * scale, top = tall / 2.0 - height / 2.0 * scale;
        return new int[] {
                (int) Math.max(0, Math.floor(left + (fromColumn * TILE - 2) * scale)), (int) Math.max(0, Math.floor(top + (row * TILE - 2) * scale)),
                (int) Math.min(wide, Math.ceil(left + (toColumn * TILE + TILE + 2) * scale)), (int) Math.min(tall, Math.ceil(top + (row * TILE + TILE + 2) * scale))};
    }

    /** Into {@link #raw}; stops after so many bytes. */
    private int unpack(byte[] from, int most) throws IOException {
        inflater.reset();
        inflater.setInput(from);
        int size = 0;
        try {
            while (size < most && !inflater.finished()) {
                if (size == raw.length) raw = java.util.Arrays.copyOf(raw, 2 * raw.length);
                int got = inflater.inflate(raw, size, Math.min(raw.length, most) - size);
                if (got == 0 && !inflater.finished()) throw new IOException("A picture is cut off");
                size += got;
            }
        } catch (DataFormatException damaged) {
            throw new IOException(damaged);
        }
        return size;
    }

    void close() { inflater.end(); }

    static byte clamp(float value) { return (byte) (value <= 0 ? 0 : value >= 255 ? 255 : Math.round(value)); }

    /** How coarsely each coefficient is kept: brightness, then color. */
    static float[] steps(float base, float slope, float color) {
        float[] out = new float[128];
        for (int v = 0; v < 8; v++) for (int u = 0; u < 8; u++) {
            out[8 * v + u] = base + slope * (u + v);
            out[64 + 8 * v + u] = color * out[8 * v + u];
        }
        return out;
    }

    private static int[] order() {
        int[] out = new int[64];
        for (int sum = 0, i = 0; sum < 15; sum++) for (int k = 0; k <= sum; k++) {
            int u = sum % 2 == 0 ? k : sum - k, v = sum - u;
            if (u < 8 && v < 8) out[i++] = 8 * v + u;
        }
        return out;
    }

    private static float[] wave() {
        float[] out = new float[64];
        for (int k = 0; k < 8; k++) for (int i = 0; i < 8; i++) out[8 * k + i] = (float) (Math.cos((2 * i + 1) * k * Math.PI / 16) * (k == 0 ? Math.sqrt(1 / 8.0) : 0.5));
        return out;
    }
}

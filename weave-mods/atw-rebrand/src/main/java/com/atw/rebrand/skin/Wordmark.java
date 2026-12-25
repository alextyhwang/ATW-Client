package com.atw.rebrand.skin;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** The raised title lettering, drawn on a grid of whole pixels. A, T and W are the supplied artwork's letterforms. */
final class Wordmark {
    private static final Map<Character, String[]> LETTERS = new HashMap<>();
    static {
        LETTERS.put('A', new String[]{"#######", "#######", "###.###", "###.###", "#######", "#######", "###.###", "###.###", "###.###", "###.###"});
        LETTERS.put('B', new String[]{"######.", "#######", "###.###", "###.###", "######.", "######.", "###.###", "###.###", "#######", "######."});
        LETTERS.put('C', new String[]{"######", "######", "###...", "###...", "###...", "###...", "###...", "###...", "######", "######"});
        LETTERS.put('E', new String[]{"#######", "#######", "###....", "###....", "######.", "######.", "###....", "###....", "#######", "#######"});
        LETTERS.put('G', new String[]{"#######", "#######", "###....", "###....", "###.###", "###.###", "###.###", "###.###", "#######", "#######"});
        LETTERS.put('I', new String[]{"###", "###", "###", "###", "###", "###", "###", "###", "###", "###"});
        LETTERS.put('K', new String[]{"###..##", "###..##", "###.###", "###.###", "######.", "######.", "###.###", "###.###", "###..##", "###..##"});
        LETTERS.put('L', new String[]{"###...", "###...", "###...", "###...", "###...", "###...", "###...", "###...", "######", "######"});
        LETTERS.put('M', new String[]{"###....###", "###....###", "####..####", "####..####", "##########", "##########", "###.##.###", "###.##.###", "###....###", "###....###"});
        LETTERS.put('N', new String[]{"###..###", "###..###", "####.###", "####.###", "########", "########", "###.####", "###.####", "###..###", "###..###"});
        LETTERS.put('O', new String[]{"#######", "#######", "###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "#######", "#######"});
        LETTERS.put('P', new String[]{"#######", "#######", "###.###", "###.###", "#######", "#######", "###....", "###....", "###....", "###...."});
        LETTERS.put('R', new String[]{"#######", "#######", "###.###", "###.###", "#######", "#######", "######.", "###.###", "###.###", "###.###"});
        LETTERS.put('S', new String[]{"#######", "#######", "###....", "###....", "#######", "#######", "....###", "....###", "#######", "#######"});
        LETTERS.put('T', new String[]{"#######", "#######", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###.."});
        LETTERS.put('U', new String[]{"###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "#######", "#######"});
        LETTERS.put('W', new String[]{"###....###", "###....###", "###....###", "###.##.###", "###.##.###", "##########", "##########", "####..####", ".###..###.", ".###..###."});
        LETTERS.put('Y', new String[]{"###.###", "###.###", "###.###", "###.###", "#######", "#######", "..###..", "..###..", "..###..", "..###.."});
    }
    static final int HEIGHT = 10;
    private static final int OUTLINE = 0x15161D, WHITE_EDGE = 0x6B7384;
    private static final Map<String, Baked> BAKED = new HashMap<>();

    private record Baked(DynamicTexture texture, int width, int height, int margin) {}

    private Wordmark() {}

    /**
     * The one spacing there is, whatever the size: a third more than a square between letters, and the same as three and a half such gaps between
     * words. The mark is only ever scaled as a whole, by whole pixels for a square. src/launch/launchshow.cpp and scripts/generate_branding.py
     * have the same numbers.
     */
    static int gap(int cell) { return Math.round(cell * 4 / 3f); }

    static int word(int cell) { return Math.round(cell * 14 / 3f); }

    /** The whole mark in real pixels when a grid square takes this many. */
    static int across(String text, int cell) {
        int across = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') { across += word(cell); continue; }
            if (i > 0 && text.charAt(i - 1) != ' ') across += gap(cell);
            across += LETTERS.get(text.charAt(i))[0].length() * cell;
        }
        return across;
    }

    /** Real pixels per grid square: the largest size that is not wider than this. */
    static int cell(String text, float width) {
        int cell = 1;
        while (across(text, cell + 1) <= width) cell++;
        return cell;
    }

    /** The width the mark really has where the design has room for this much. */
    static int width(String text, float room) { return across(text, cell(text, room)); }

    /** Letters plus the raised edge under them, for placing the title. */
    static float height(String text, float width) { int cell = cell(text, width); return HEIGHT * cell + depth(cell); }

    private static int depth(int cell) { return Math.round(cell * 2.25f); }

    /** The first word of the client's name takes the accent; everything else is white. */
    static void draw(String text, float centerX, float top, float room) {
        Theme.Accent accent = text.startsWith("ATW") ? Theme.accent() : null;
        int cell = cell(text, room);
        Paint.mark("title", text, Math.round(centerX - across(text, cell) / 2f), Math.round(top), across(text, cell), height(text, room));
        if (Paint.dry()) return;
        Baked baked = baked(text, cell, accent);
        Paint.texture(baked.texture.getGlTextureId(), Math.round(centerX - across(text, cell) / 2f) - baked.margin,
                Math.round(top) - baked.margin, baked.width, baked.height, 0, 0, 1, 1, 0xFFFFFFFF);
    }

    private static Baked baked(String text, int cell, Theme.Accent accent) {
        // The shadow has the page's scale.
        String key = text + cell + accent + Paint.s;
        Baked baked = BAKED.get(key);
        if (baked == null) {
            if (BAKED.size() > 24) { BAKED.values().forEach(b -> b.texture.deleteGlTexture()); BAKED.clear(); }
            BAKED.put(key, baked = bake(text, cell, accent));
        }
        return baked;
    }

    private record Block(int row, boolean top, boolean accented, float x, float y) {}

    private static java.util.List<Block> blocks(String text, float centerX, float top, int cell) {
        java.util.List<Block> out = new java.util.ArrayList<>();
        int left = Math.round(centerX - across(text, cell) / 2f), x = 0;
        boolean accented = text.startsWith("ATW");
        for (char c : text.toCharArray()) {
            if (c == ' ') { x += word(cell) - gap(cell); accented = false; continue; }
            String[] rows = LETTERS.get(c);
            for (int row = 0; row < HEIGHT; row++) for (int column = 0; column < rows[0].length(); column++)
                if (rows[row].charAt(column) == '#') out.add(new Block(row, row == 0 || rows[row - 1].charAt(column) != '#', accented, left + x + column * cell, Math.round(top) + row * cell));
            x += rows[0].length() * cell + gap(cell);
        }
        return out;
    }

    private static int face(Block block, int row, Theme.Accent accent) {
        float down = row / (float) HEIGHT;
        return 0xFF000000 | (block.accented ? shade(down, Paint.mix(accent.top, 0xFFFFFF, 0.17f), Paint.mix(accent.top, accent.middle, 0.45f), accent.middle) : shade(down, 0xFFFFFF, 0xF1F4FA, 0xC6CEDD));
    }

    /** The title growing from one size and place to another, square by square. */
    static void between(String text, float centerX, float top, float width, float nextTop, float nextWidth, float moved) {
        Theme.Accent accent = Theme.accent();
        int from = cell(text, width), to = cell(text, nextWidth);
        float cell = from + (to - from) * moved, depth = depth(from) + (depth(to) - depth(from)) * moved, line = Math.max(1, cell / 2);
        // The baked title stretched underneath keeps the soft shadow; the squares cover its letters.
        Baked baked = baked(text, from, accent);
        float scale = cell / from, up = top + (nextTop - top) * moved;
        Paint.texture(baked.texture.getGlTextureId(), centerX - baked.width * scale / 2, up - baked.margin * scale, baked.width * scale, baked.height * scale, 0, 0, 1, 1, 0xFFFFFFFF);
        java.util.List<Block> a = blocks(text, centerX, top, from), b = blocks(text, centerX, nextTop, to);
        Paint.begin();
        for (int pass = 0; pass < 3; pass++) for (int i = 0; i < a.size(); i++) {
            Block one = a.get(i), two = b.get(i);
            float x = one.x + (two.x - one.x) * moved, y = one.y + (two.y - one.y) * moved, size = cell + 0.2f;
            if (pass == 0) Paint.rect(x - line, y - line, size + 2 * line, size + depth + 2 * line, 0xFF000000 | OUTLINE);
            else if (pass == 1) Paint.rect(x, y, size, size + depth, 0xFF000000 | (one.accented ? accent.bottom : WHITE_EDGE));
            else {
                Paint.gradient(x, y, size, size, face(one, one.row, accent), face(one, one.row + 1, accent));
                if (one.top) Paint.rect(x, y, size, line, 0xFF000000 | (one.accented ? Paint.mix(accent.top, 0xFFFFFF, 0.6f) : 0xFFFFFF));
            }
        }
        Paint.end();
    }

    /** Shaded faces with a lit top edge, a deep solid edge below, a dark outline and a soft shadow. */
    static BufferedImage paint(String text, int cell, int margin, Theme.Accent accent) {
        int across = across(text, cell), depth = depth(cell), line = Math.max(1, Math.round(cell / 2f)), tall = HEIGHT * cell;
        int width = across + 2 * margin, height = tall + depth + 2 * margin;
        int left = margin;
        // 0 is empty, 1 a white letter, 2 a letter in the accent.
        byte[] face = new byte[width * height], body = new byte[width * height];
        byte ink = (byte) (accent == null ? 1 : 2);
        for (char c : text.toCharArray()) {
            if (c == ' ') { left += word(cell) - gap(cell); ink = 1; continue; }
            String[] rows = LETTERS.get(c);
            for (int py = 0; py < tall; py++) for (int px = 0; px < rows[0].length() * cell; px++)
                if (rows[py / cell].charAt(px / cell) == '#') face[(margin + py) * width + left + px] = ink;
            left += rows[0].length() * cell + gap(cell);
        }
        rows(height, y -> {
            for (int px = 0; px < width; px++)
                for (int up = 0; up <= depth && up <= y && body[y * width + px] == 0; up++) body[y * width + px] = face[(y - up) * width + px];
        });
        float[] soft = new float[width * height];
        for (int i = 0; i < soft.length; i++) soft[i] = body[i] != 0 ? 1 : 0;
        float spread = 9 * Paint.s;
        float[] shadow = blur(blur(soft, width, height, spread, true), width, height, spread, false);
        int fall = Math.round(5 * Paint.s);
        int[] pixels = new int[width * height];
        rows(height, y -> { for (int px = 0; px < width; px++) {
            int i = y * width + px, color;
            if (face[i] != 0) {
                float down = (y - margin) / (float) (tall - 1);
                boolean lit = y < line || face[i - line * width] == 0;
                color = 0xFF000000 | (face[i] == 1 ? lit ? 0xFFFFFF : shade(down, 0xFFFFFF, 0xF1F4FA, 0xC6CEDD)
                        : lit ? Paint.mix(accent.top, 0xFFFFFF, 0.6f) : shade(down, Paint.mix(accent.top, 0xFFFFFF, 0.17f), Paint.mix(accent.top, accent.middle, 0.45f), accent.middle));
            } else if (body[i] != 0) color = 0xFF000000 | (body[i] == 1 ? WHITE_EDGE : accent.bottom);
            else if (near(body, width, height, px, y, line)) color = 0xFF000000 | OUTLINE;
            else color = Math.round(0x99 * (y >= fall ? shadow[i - fall * width] : 0)) << 24 | 0x0C0D18;
            pixels[i] = color;
        } });
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        return image;
    }

    /** Each row for itself, on all processors: this is painted while the game starts. */
    private static void rows(int height, java.util.function.IntConsumer row) {
        java.util.stream.IntStream.range(0, height).parallel().forEach(row);
    }

    private static int shade(float down, int top, int middle, int bottom) {
        return down < 0.55f ? Paint.mix(top, middle, down / 0.55f) : Paint.mix(middle, bottom, (down - 0.55f) / 0.45f);
    }

    private static boolean near(byte[] body, int width, int height, int x, int y, int reach) {
        for (int py = Math.max(0, y - reach); py <= Math.min(height - 1, y + reach); py++)
            for (int px = Math.max(0, x - reach); px <= Math.min(width - 1, x + reach); px++) if (body[py * width + px] != 0) return true;
        return false;
    }

    private static Baked bake(String text, int cell, Theme.Accent accent) {
        int margin = (int) Math.ceil(30 * Paint.s);
        BufferedImage image = paint(text, cell, margin, accent);
        return new Baked(new DynamicTexture(image), image.getWidth(), image.getHeight(), margin);
    }

    /**
     * As soft as a bell curve of this deviation, which three averages in a row come very close to. An average costs the same however wide it is, because each step only
     * adds one square and takes one away. Empty outside. The exact curve took a quarter of a second for the first menu.
     */
    static float[] blur(float[] in, int width, int height, float deviation, boolean across) {
        // The widths of W. Wells, "Efficient synthesis of Gaussian filters by cascaded uniform filters".
        int low = (int) Math.sqrt(4 * deviation * deviation + 1), narrow = low % 2 == 0 ? low - 1 : low;
        long few = Math.round((12 * deviation * deviation - 3 * narrow * narrow - 12 * narrow - 9) / (-4 * narrow - 4));
        float[] from = in, to = new float[in.length], spare = new float[in.length];
        for (int i = 0; i < 3; i++) {
            average(from, to, width, height, (i < few ? narrow : narrow + 2) / 2, across);
            from = to;
            to = spare;
            spare = from;
        }
        return from;
    }

    private static void average(float[] in, float[] out, int width, int height, int reach, boolean across) {
        float share = 1f / (2 * reach + 1);
        if (across) {
            for (int y = 0; y < height; y++) {
                int row = y * width;
                float sum = 0;
                for (int x = 0; x < Math.min(reach, width); x++) sum += in[row + x];
                for (int x = 0; x < width; x++) {
                    if (x + reach < width) sum += in[row + x + reach];
                    if (x > reach) sum -= in[row + x - reach - 1];
                    out[row + x] = sum * share;
                }
            }
            return;
        }
        float[] sums = new float[width];
        for (int y = 0; y < Math.min(reach, height); y++) for (int x = 0; x < width; x++) sums[x] += in[y * width + x];
        for (int y = 0; y < height; y++) {
            if (y + reach < height) for (int x = 0, at = (y + reach) * width; x < width; x++) sums[x] += in[at + x];
            if (y > reach) for (int x = 0, at = (y - reach - 1) * width; x < width; x++) sums[x] -= in[at + x];
            for (int x = 0, at = y * width; x < width; x++) out[at + x] = sums[x] * share;
        }
    }
}

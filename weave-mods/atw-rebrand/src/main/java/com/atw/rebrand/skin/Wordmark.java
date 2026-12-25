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
    static final String NAME = "ATW CLIENT";
    private static final int OUTLINE = 0x15161D, WHITE_EDGE = 0x6B7384;
    private static final Map<String, Baked> BAKED = new HashMap<>();

    private record Baked(DynamicTexture texture, int width, int height, int margin) {}

    private Wordmark() {}

    /**
     * The one spacing there is, whatever the size: a third more than a square between letters, and the same as three and a half such gaps between
     * words. A square is 2 GUI pixels beside the tabs and 3 on the loading screen; everything here is rounded
     * in GUI pixels, so the mark is the same picture in every window. Only on the main menu and above the Esc menu it is counted in real pixels (above). src/launch/launchshow.cpp and scripts/generate_branding.py have the same numbers.
     */
    static int gap(int cell) { return Math.round(cell * 4 / 3f); }

    static int word(int cell) { return Math.round(cell * 14 / 3f); }

    /** The whole mark when a grid square takes this many GUI pixels, in GUI pixels. */
    static int across(String text, int cell) {
        int across = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') { across += word(cell); continue; }
            if (i > 0 && text.charAt(i - 1) != ' ') across += gap(cell);
            across += LETTERS.get(text.charAt(i))[0].length() * cell;
        }
        return across;
    }

    /** In design pixels, two for each GUI pixel. */
    static float width(String text, int square) { return 2 * across(text, square); }

    /** Letters plus the raised edge under them, for placing the title. */
    static float height(int square) { return 2 * (HEIGHT * square + depth(square)); }

    static int depth(int square) { return Math.round(square * 2.25f); }

    static int line(int square) { return Math.max(1, Math.round(square / 2f)); }

    /** square is how many GUI pixels a square of the letters has. The first word of the client's name takes the accent; everything else is white. */
    static void draw(String text, float centerX, float top, int square) {
        Theme.Accent accent = text.startsWith("ATW") ? Theme.accent() : null;
        float wide = across(text, square) * Paint.cell(), left = Math.round(centerX - wide / 2);
        Paint.mark("title", text, left, Math.round(top), wide, height(square) * Paint.s);
        if (Paint.dry()) return;
        Baked baked = baked(text, square, accent);
        Paint.texture(baked.texture.getGlTextureId(), left - baked.margin, Math.round(top) - baked.margin, baked.width, baked.height, 0, 0, 1, 1, 0xFFFFFFFF);
    }

    /**
     * The name on the main menu, ending at bottom. Its buttons are narrower than the loading screen's bar, so the name gets smaller on its way there: moved is 0 for the loading
     * screen, where it begins at from, and 1 for the menu.
     */
    static void menu(float centerX, float from, float bottom, float moved) {
        int square = square(MENU);
        if (moved >= 1) { above(centerX, bottom, MENU); return; }
        Baked large = baked(NAME, Room.MARK, Theme.accent());
        // Painted before the way ends, or that would stand still for a moment.
        fine(NAME, square, Theme.accent());
        float scale = 1 + (across(NAME, square) / (across(NAME, Room.MARK) * Paint.cell()) - 1) * moved, wide = large.width * scale, to = bottom - tall(square);
        Paint.texture(large.texture.getGlTextureId(), centerX - wide / 2, from + (to - from) * moved - large.margin * scale, wide, large.height * scale, 0, 0, 1, 1, 0xFFFFFFFF);
    }

    /** How many GUI pixels a square has on the main menu and above the Esc menu. */
    static final float MENU = 2.1f, GAME = 1.8f;

    /** The nearest whole number of real pixels: 4, 6, 8, 11 and 13 on the main menu for GUI pixels of 2 to 6, and 4, 5, 7, 9 and 11 above the Esc menu. */
    static int square(float gui) { return Math.max(1, Math.round(Paint.cell() * gui)); }

    private static int tall(int square) { return HEIGHT * square + depth(square); }

    /** The name with its lower edge at bottom, in squares of whole real pixels. */
    static void above(float centerX, float bottom, float gui) {
        int square = square(gui);
        float left = Math.round(centerX - across(NAME, square) / 2f), top = Math.round(bottom) - tall(square);
        Paint.mark("logo", NAME, left, top, across(NAME, square), tall(square));
        if (Paint.dry()) return;
        Baked name = fine(NAME, square, Theme.accent());
        Paint.texture(name.texture.getGlTextureId(), left - name.margin, top - name.margin, name.width, name.height, 0, 0, 1, 1, 0xFFFFFFFF);
    }

    private static Baked fine(String text, int pixels, Theme.Accent accent) {
        String key = text + "fine" + pixels + accent + Paint.s;
        Baked baked = BAKED.get(key);
        if (baked != null) return baked;
        int unit = Math.max(1, Math.round(Paint.cell())), margin = 15 * unit;
        BufferedImage image = paint(text, pixels, 1, unit, margin, accent);
        BAKED.put(key, baked = new Baked(new DynamicTexture(image), image.getWidth(), image.getHeight(), margin));
        return baked;
    }

    private static Baked baked(String text, int square, Theme.Accent accent) {
        String key = text + square + accent + Paint.s;
        Baked baked = BAKED.get(key);
        if (baked == null) {
            if (BAKED.size() > 24) { BAKED.values().forEach(b -> b.texture.deleteGlTexture()); BAKED.clear(); }
            BAKED.put(key, baked = bake(text, square, accent));
        }
        return baked;
    }

    /** Shaded faces with a lit top edge, a deep solid edge below, a dark outline and a soft shadow. unit is how many real pixels a GUI pixel has. */
    static BufferedImage paint(String text, int square, int unit, int margin, Theme.Accent accent) { return paint(text, square, unit, unit, margin, accent); }

    /** soft is what the shadow is measured in. */
    private static BufferedImage paint(String text, int square, int unit, int soft, int margin, Theme.Accent accent) {
        int cell = square * unit, across = across(text, square) * unit, depth = depth(square) * unit, line = line(square) * unit, tall = HEIGHT * cell;
        int width = across + 2 * margin, height = tall + depth + 2 * margin;
        int left = margin;
        // 0 is empty, 1 a white letter, 2 a letter in the accent.
        byte[] face = new byte[width * height], body = new byte[width * height];
        byte ink = (byte) (accent == null ? 1 : 2);
        for (char c : text.toCharArray()) {
            if (c == ' ') { left += (word(square) - gap(square)) * unit; ink = 1; continue; }
            String[] rows = LETTERS.get(c);
            for (int py = 0; py < tall; py++) for (int px = 0; px < rows[0].length() * cell; px++)
                if (rows[py / cell].charAt(px / cell) == '#') face[(margin + py) * width + left + px] = ink;
            left += rows[0].length() * cell + gap(square) * unit;
        }
        rows(height, y -> {
            for (int px = 0; px < width; px++)
                for (int up = 0; up <= depth && up <= y && body[y * width + px] == 0; up++) body[y * width + px] = face[(y - up) * width + px];
        });
        float[] shape = new float[width * height];
        for (int i = 0; i < shape.length; i++) shape[i] = body[i] != 0 ? 1 : 0;
        float spread = 4.5f * soft;
        float[] shadow = blur(blur(shape, width, height, spread, true), width, height, spread, false);
        int fall = 2 * soft;
        int[] pixels = new int[width * height];
        rows(height, y -> { for (int px = 0; px < width; px++) {
            int i = y * width + px, color;
            if (face[i] != 0) {
                float down = (y - margin) / unit * unit / (float) (tall - unit);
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

    private static Baked bake(String text, int square, Theme.Accent accent) {
        int unit = Math.max(1, Math.round(Paint.cell())), margin = 15 * unit;
        BufferedImage image = paint(text, square, unit, margin, accent);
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

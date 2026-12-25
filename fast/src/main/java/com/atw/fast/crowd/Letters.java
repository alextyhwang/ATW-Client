package com.atw.fast.crowd;

/** Lays out one line of formatted text in Minecraft's old way, letter by letter: colors, bold, italic, lines. Not for text that changes by itself (code k). */
public final class Letters {
    /** What the game knows about its font. */
    public interface Font {
        /** How far a letter of the plain picture goes, by its number there. */
        float advance(int letter);
        /** First and last column of a sign in its page, four bits each; 0 when it has no picture. */
        int columns(char sign);
        /** Only pages, no plain letters. */
        boolean pagesOnly();
        float bold();
        /** RGB of a color code, 16 to 31 are the shadows. */
        int code(int number);
        /** Where a letter of the plain picture has points, in eighths of its square: left, top, right, bottom. Null when nobody looked. */
        default float[] points(int letter) { return null; }
    }

    /**
     * For {@link Font#points}: looks through the plain picture, 16 letters in a row, its points as Java has them. A letter without any gets four zeros. Most letters fill
     * less than half of their square, and the graphics card works on empty points like on others.
     */
    public static float[][] points(int[] argb, int width, int height) {
        float[][] out = new float[256][];
        int wide = width / 16, high = height / 16;
        for (int letter = 0; letter < 256; letter++) {
            int left = wide, top = high, right = 0, bottom = 0;
            for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) {
                if (argb[(letter / 16 * high + y) * width + letter % 16 * wide + x] >>> 24 == 0) continue;
                left = Math.min(left, x); top = Math.min(top, y); right = Math.max(right, x + 1); bottom = Math.max(bottom, y + 1);
            }
            out[letter] = right == 0 ? new float[4] : new float[]{left * 8F / wide, top * 8F / high, right * 8F / wide, bottom * 8F / high};
        }
        return out;
    }

    /** The order of the plain picture, 16 in a row: the old code page 437 with Minecraft's own first rows. */
    public static final String PLAIN = "\u00c0\u00c1\u00c2\u00c8\u00ca\u00cb\u00cd\u00d3\u00d4\u00d5\u00da\u00df\u00e3\u00f5\u011f\u0130\u0131\u0152\u0153\u015e\u015f\u0174\u0175\u017e\u0207"
            + "\0\0\0\0\0\0\0 !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\0"
            + "\u00c7\u00fc\u00e9\u00e2\u00e4\u00e0\u00e5\u00e7\u00ea\u00eb\u00e8\u00ef\u00ee\u00ec\u00c4\u00c5\u00c9\u00e6\u00c6\u00f4\u00f6\u00f2\u00fb\u00f9\u00ff\u00d6\u00dc\u00f8\u00a3\u00d8\u00d7\u0192"
            + "\u00e1\u00ed\u00f3\u00fa\u00f1\u00d1\u00aa\u00ba\u00bf\u00ae\u00ac\u00bd\u00bc\u00a1\u00ab\u00bb\u2591\u2592\u2593\u2502\u2524\u2561\u2562\u2556\u2555\u2563\u2551\u2557\u255d\u255c\u255b\u2510"
            + "\u2514\u2534\u252c\u251c\u2500\u253c\u255e\u255f\u255a\u2554\u2569\u2566\u2560\u2550\u256c\u2567\u2568\u2564\u2565\u2559\u2558\u2552\u2553\u256b\u256a\u2518\u250c\u2588\u2584\u258c\u2590\u2580"
            + "\u03b1\u03b2\u0393\u03c0\u03a3\u03c3\u03bc\u03c4\u03a6\u0398\u03a9\u03b4\u221e\u2205\u2208\u2229\u2261\u00b1\u2265\u2264\u2320\u2321\u00f7\u2248\u00b0\u2219\u00b7\u221a\u207f\u00b2\u25a0\0";
    private static final String CODES = "0123456789abcdefklmnor";
    private static final short[] NUMBER = new short[65536];
    static {
        java.util.Arrays.fill(NUMBER, (short) -1);
        for (int i = PLAIN.length() - 1; i >= 0; i--) NUMBER[PLAIN.charAt(i)] = (short) i;
    }

    private Letters() {}

    /** Adds the line's quads. The color is 0xAARRGGBB; codes in the text change all but its alpha. False when it cannot be laid out once and for all; what was added is taken back. */
    public static boolean lay(Quads out, Font font, String text, float x, float y, int argb, boolean shadow, int more) {
        int start = out.count, alpha = argb & 0xFF000000, color = alpha | swap(argb);
        float at = x;
        boolean bold = false, struck = false, under = false, italic = false, pages = font.pagesOnly();
        int plain = color, behind = (shadow ? Quads.BEHIND : 0) + more;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == 167 && i + 1 < text.length()) {
                int code = CODES.indexOf(Character.toLowerCase(text.charAt(++i)));
                if (code < 16) {
                    bold = struck = under = italic = false;
                    if (code < 0) code = 15;
                    color = alpha | swap(font.code(shadow ? code + 16 : code));
                } else if (code == 16) { out.drop(start); return false; }
                else if (code == 17) bold = true;
                else if (code == 18) struck = true;
                else if (code == 19) under = true;
                else if (code == 20) italic = true;
                else { bold = struck = under = italic = false; color = plain; }
                continue;
            }
            int number = NUMBER[c];
            float step = number != -1 && !pages ? font.bold() : 0.5F;
            // The shadow of a page's sign lies half a pixel nearer.
            float back = (c == 0 || number == -1 || pages) && shadow ? step : 0;
            float wide = sign(out, font, c, number, pages, at - back, y - back, color, italic, behind);
            if (bold) {
                sign(out, font, c, number, pages, at + step - back, y - back, color, italic, behind);
                wide += step;
            }
            if (struck) out.quad(Quads.LINE + behind, -1, color, at, y + 4, at + wide, y + 4, at + wide, y + 3, at, y + 3, 0, 0, 0, 0);
            if (under) out.quad(Quads.LINE + behind, -1, color, at - 1, y + 9, at + wide, y + 9, at + wide, y + 8, at - 1, y + 8, 0, 0, 0, 0);
            at += wide;
        }
        return true;
    }

    private static float sign(Quads out, Font font, char c, int number, boolean pages, float x, float y, int color, boolean italic, int behind) {
        if (c == ' ') return pages ? 4 : font.advance(number);
        float lean = italic ? 1 : 0;
        if (number != -1 && !pages) {
            float u = number % 16 * 8, v = number / 16 * 8, wide = 7.99F - 1;
            float[] has = font.points(number);
            if (has != null) {
                float left = has[0], top = has[1], right = Math.min(wide, has[2]), bottom = Math.min(7.99F, has[3]);
                if (right <= left || bottom <= top) return font.advance(number);
                // The slant of the whole square, as far as it has gone there.
                float high = lean * (1 - 2 * top / 7.99F), low = lean * (1 - 2 * bottom / 7.99F);
                out.quad(Quads.LETTER + behind, -1, color, x + left + high, y + top, x + left + low, y + bottom, x + right + low, y + bottom, x + right + high, y + top,
                        (u + left) / 128, (v + top) / 128, (u + right) / 128, (v + bottom) / 128);
                return font.advance(number);
            }
            out.quad(Quads.LETTER + behind, -1, color, x + lean, y, x - lean, y + 7.99F, x + wide - lean, y + 7.99F, x + wide + lean, y, u / 128, v / 128, (u + wide) / 128, (v + 7.99F) / 128);
            return font.advance(number);
        }
        int columns = font.columns(c);
        if (columns == 0) return 0;
        float first = columns >>> 4 & 15, last = (columns & 15) + 1;
        float u = c % 16 * 16 + first, v = (c & 255) / 16 * 16, wide = last - first - 0.02F;
        out.quad(Quads.LETTER + behind, c / 256, color, x + lean, y, x - lean, y + 7.99F, x + wide / 2 - lean, y + 7.99F, x + wide / 2 + lean, y, u / 256, v / 256, (u + wide) / 256, (v + 15.98F) / 256);
        return (last - first) / 2 + 1;
    }

    /** 0xRRGGBB to red in the lowest byte. */
    public static int swap(int rgb) { return (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16 & 0xFF; }
}

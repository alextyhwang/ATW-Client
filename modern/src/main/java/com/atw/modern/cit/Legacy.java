package com.atw.modern.cit;

/** Puts styled text back into the text with color codes that 1.8 had and that rules are written for. */
final class Legacy {
    private static final int[] COLORS = {0, 0xAA, 0xAA00, 0xAAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
    private static final String FORMATS = "klmno";

    private final StringBuilder out = new StringBuilder();
    private int color = -1, formats;

    /** color: RGB or -1; formats: bits for obfuscated, bold, strikethrough, underlined, italic. */
    void add(String text, int color, int formats) {
        if (text.isEmpty()) return;
        int code = -1;
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == color) code = i;
        if (code != this.color || formats != this.formats) {
            boolean restart = code != this.color || (this.formats & ~formats) != 0;     // a color code also ends the formats
            if (restart && code >= 0) out.append('\u00a7').append(Character.forDigit(code, 16));
            else if (restart && (this.color >= 0 || this.formats != 0)) out.append("\u00a7r");
            int fresh = restart ? formats : formats & ~this.formats;
            for (int i = 0; i < FORMATS.length(); i++) if ((fresh >> i & 1) != 0) out.append('\u00a7').append(FORMATS.charAt(i));
            this.color = code;
            this.formats = formats;
        }
        out.append(text);
    }

    @Override
    public String toString() {
        return out.toString();
    }
}

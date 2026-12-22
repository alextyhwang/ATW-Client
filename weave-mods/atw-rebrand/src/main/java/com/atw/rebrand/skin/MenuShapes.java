package com.atw.rebrand.skin;

/** Lunar's rounded rectangles, redrawn as the launcher's square surfaces while a menu is open. */
public final class MenuShapes {
    private static boolean drawing;
    private static final float BUTTON_HEIGHT = 40;

    private MenuShapes() {}

    public static void menuStarts() {
        drawing = !LunarButtons.failed();
        right = left - 1;
    }

    public static void menuEnds() { drawing = false; }

    public static boolean box(float x, float y, float width, float height, float radius, int outer, int inner, int fill) {
        if (!drawing) return false;
        if (height > BUTTON_HEIGHT) { flat(x, y, width, height, 0xFF343435, true); return true; }
        Tone tone = Tone.of(fill);
        // A bright inner line is how Lunar marks the chosen value in a row of options.
        surface(x, y, width, height, tone == Tone.ACCENT || tone == Tone.GREY && inner >>> 24 > 0x60, part(fill >>> 24, 0x20, 0x45));
        return true;
    }

    public static float white(Object color, float offset) { return 1f; }

    /** Video settings: OptiFine writes its version where Lunar puts its own. */
    public static boolean crowded() { return net.minecraft.client.Minecraft.getMinecraft().currentScreen instanceof net.minecraft.client.gui.GuiVideoSettings; }

    private static float left, top, right, bottom;

    /** A raised control whose height includes its lower edge. */
    static void surface(float x, float y, float width, float height, boolean accent, float over) {
        float unit = Paint.open(), tall = height * unit;
        MenuText.useScale(unit);
        Surface.Size size = Surface.Size.of(tall / Paint.s - 4);
        float face = tall - Math.round(size.edge * Paint.s);
        Surface.raised(x * unit, y * unit, width * unit, face, size, accent ? Theme.accent() : null, over, false, true);
        Paint.close();
        left = x; top = y; right = x + width; bottom = y + face / unit;
    }

    private static void flat(float x, float y, float width, float height, int color, boolean edged) {
        float unit = Paint.open();
        MenuText.useScale(unit);
        Paint.begin();
        if (edged) Paint.rect(x * unit, (y + height) * unit, width * unit, 4 * Paint.s, 0xFF19191D);
        Paint.rect(x * unit, y * unit, width * unit, height * unit, color);
        Paint.end();
        Paint.close();
    }

    /** Middle of the last button's face. */
    static float buttonMiddle() { return (top + bottom) / 2; }

    /** Labels on a raised surface are white, whatever gray Lunar dims them to. */
    static boolean onButton(float x, float y) { return drawing && x >= left && x <= right && y >= top && y <= bottom; }

    /** Text inputs stay recessed so they do not look like buttons. */
    public static void field(Object matrix, float x, float y, float width, float height, float radius, int outer, int inner, int fill) {
        flat(x, y, width, height, 0xFF1B1B1E, false);
    }

    public static boolean fill(float x, float y, float width, float height, float radius, int color) {
        if (!drawing) return false;
        Tone tone = Tone.of(color);
        // Color settings are previewed as squares.
        if (tone != Tone.GREY && Math.abs(width - height) > 0.5f && height >= 6 && height <= BUTTON_HEIGHT) surface(x, y, width, height, tone == Tone.ACCENT, 0);
        else flat(x, y, width, height, height > BUTTON_HEIGHT && color >>> 24 >= 0x90 && (color & 255) < 0x40 ? 0xFF252526 : color, false);
        return true;
    }

    public static boolean cornerFill(float x, float y, float width, float height, float radius, int color) {
        return fill(x, y, width, height, radius, color);
    }

    /** The raised surfaces have no outlines. */
    public static boolean outline(float x, float y, float width, float height, float radius, int color) { return drawing; }

    public static boolean cornerOutline(float x, float y, float width, float height, float radius, int color) { return drawing; }

    private static float part(int value, int from, int to) {
        return Math.max(0f, Math.min(1f, (value - from) / (float) (to - from)));
    }

    /** What Lunar's color was saying. */
    enum Tone {
        GREY, ACCENT, NEUTRAL;

        /** Lunar's own button colors. Anything else, such as a color setting, is shown as it is. */
        private static final int[] ON = {0x29D67A, 0x45B26B, 0x3BBE54, 0x4F94FC, 0x5788D2, 0x4F9400};
        private static final int[] OFF = {0xDE2152, 0xF23151, 0xFD3469, 0xD94242};

        static Tone of(int argb) {
            if (near(argb, OFF)) return NEUTRAL;
            // Dimmed blue and green mark filters that are not selected.
            return near(argb, ON) ? argb >>> 24 >= 0xA0 ? ACCENT : NEUTRAL : GREY;
        }

        private static boolean near(int argb, int[] colors) {
            for (int color : colors) {
                int distance = 0;
                for (int shift = 0; shift < 24; shift += 8) distance = Math.max(distance, Math.abs((argb >> shift & 255) - (color >> shift & 255)));
                if (distance <= 6) return true;
            }
            return false;
        }
    }
}

package com.atw.rebrand.skin;

/**
 * The middle of the ATW Options screen, which Esc and Right Shift open in every version while the HUD around it can be dragged. In a world the order is
 * the one hands know from Minecraft's game menu: Back to Game on top, leaving below Mods and Settings. What is seldom wanted is below that, smaller.
 */
final class HudMenu {
    /** The numbers press gets. */
    static final int MODS = 0, SETTINGS = 1, BACK = 2, LEAVE = 3, ADVANCEMENTS = 4, STATISTICS = 5, HOST = 6;
    private static final float WIDTH = 440, LEFT = 720 - WIDTH / 2, GAP = 12, HIGH = MainMenu.HIGH, STEP = MainMenu.STEP, SMALL = 36, SMALL_EDGE = 4,
            /** Between the name and the buttons, and how far the middle of everything is above the window's. */
            BELOW = 30, LIFT = 10;
    /** The squares of the name. */
    private static final int MARK = 2;

    private HudMenu() {}

    /** The buttons, without the name above them. */
    private static float height(boolean playing) { return playing ? 3 * STEP + SMALL + SMALL_EDGE : HIGH + MainMenu.EDGE; }

    /** Where the name begins, on a whole GUI pixel. */
    private static float start(boolean playing) { return 405 - 2 * (float) Math.floor((LIFT + (Wordmark.height(MARK) + BELOW + height(playing)) / 2) / 2); }

    /** Where the buttons of the HUD editor begin at the lower end of the window. */
    static float barTop() { return Room.bottom() - (Room.low() ? 80 : 102); }

    /** What the buttons cover: left, top, width and height, for whoever has to tell a click on them from one on the HUD. */
    static float[] area(boolean playing) { return new float[] {LEFT, start(playing) + Wordmark.height(MARK) + BELOW, WIDTH, height(playing)}; }

    /** playing is false on the main menu, own is true in the player's own world. advancements is "Achievements" on 1.8.9. hint is whether the HUD can be dragged now. */
    static void draw(boolean playing, boolean own, String advancements, boolean hint, Page.Action press) {
        float half = (WIDTH - GAP) / 2, y = area(playing)[1];
        Wordmark.draw(Wordmark.NAME, Paint.x(720), Paint.y(start(playing)), MARK);
        if (playing) {
            button(BACK, "Back to Game", LEFT, y, WIDTH, true, press);
            y += STEP;
        }
        button(MODS, "Mods", LEFT, y, half, !playing, press);
        button(SETTINGS, "Settings", LEFT + half + GAP, y, half, false, press);
        if (playing) {
            y += STEP;
            button(LEAVE, own ? "Save and Quit to Title" : "Disconnect", LEFT, y, WIDTH, false, press);
            y += STEP;
            if (own) row(y, new int[] {ADVANCEMENTS, STATISTICS, HOST}, new String[] {advancements, "Statistics", "Host World"}, press);
            else row(y, new int[] {ADVANCEMENTS, STATISTICS}, new String[] {advancements, "Statistics"}, press);
        }
        if (!hint || Room.low()) return;
        String words = "Drag your HUD to move it";
        float size = Type.of(Type.NOTE);
        MainMenu.footer(words, Paint.x(720 - Page.width(words, Type.NOTE) / 2), Paint.y(barTop() - 28), size, Surface.TEXT);
    }

    private static void button(int number, String label, float x, float y, float width, boolean main, Page.Action press) {
        Page.button(label, x, y, width, HIGH, Surface.Size.LARGE, Type.BUTTON, main, "hud " + number, button -> press.run(number));
    }

    /** Small buttons side by side, as wide together as the ones above. Two have the same width; of three each has what its word needs and a share of the rest. */
    private static void row(float y, int[] numbers, String[] labels, Page.Action press) {
        float words = 0, rest = WIDTH - GAP * (labels.length - 1), widest = 0;
        for (String label : labels) {
            float wide = Page.width(label, Type.NOTE);
            words += wide;
            widest = Math.max(widest, wide);
        }
        boolean same = (widest + 28) * labels.length <= rest;
        // In a tiny window the letters do not get smaller any more, so the row gets wider.
        float share = Math.max(12, 2 * (float) Math.floor((rest - words) / labels.length / 2)), whole = same ? rest : words + share * labels.length, x = 720 - (whole + GAP * (labels.length - 1)) / 2;
        for (int i = 0; i < labels.length; i++) {
            float width = same ? rest / labels.length : Page.width(labels[i], Type.NOTE) + share;
            small(numbers[i], labels[i], x, y, width, press);
            x += width + GAP;
        }
    }

    private static void small(int number, String label, float x, float y, float width, Page.Action press) {
        boolean hovered = Page.area(x, y, width, SMALL, button -> press.run(number));
        float s = Paint.s, over = Surface.hover("hud " + number, hovered), size = Type.of(Type.NOTE);
        float move = Surface.raised(Paint.x(x), Paint.y(y), width * s, SMALL * s, Surface.Size.SMALL, null, over, Surface.pressed(hovered), true);
        Type.draw(label, size, Paint.x(x) + Paint.whole((width * s - Type.width(label, size)) / 2), Paint.y(y) + move + Type.inside(SMALL * s, size), Paint.mix(Surface.QUIET, Surface.LIT, over), 2 * s, Surface.TEXT_SHADOW);
    }
}

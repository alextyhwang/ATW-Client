package com.atw.rebrand.skin;

/**
 * The middle of the ATW Options screen, which Esc and Right Shift open in every version while the HUD around it can be dragged. In a world the order is
 * the one hands know from Minecraft's game menu: Back to Game on top, leaving at the bottom, everything else between them.
 */
final class HudMenu {
    /** The numbers press gets. */
    static final int MODS = 0, SETTINGS = 1, BACK = 2, LEAVE = 3, ADVANCEMENTS = 4, STATISTICS = 5, HOST = 6;
    private static final float WIDTH = 400, LEFT = 720 - WIDTH / 2, GAP = 14, HALF = (WIDTH - GAP) / 2, SIDE = 56, STEP = 70, TITLE = 83, HINT = 81;

    private HudMenu() {}

    private static float top(boolean playing) { return playing ? 335 : 379; }

    private static float height(boolean playing) { return playing ? 3 * STEP + SIDE + 5 : SIDE + 5; }

    /** What the buttons cover: left, top, width and height, for whoever has to tell a click on them from one on the HUD. */
    static float[] area(boolean playing) { return new float[] {LEFT, top(playing), WIDTH, height(playing)}; }

    /** playing is false on the main menu, own is true in the player's own world. advancements is "Achievements" on 1.8.9. hint is whether the HUD can be dragged now. */
    static void draw(boolean playing, boolean own, String advancements, boolean hint, Page.Action press) {
        float s = Paint.s, size = Type.size(20 * s), y = top(playing);
        Wordmark.draw("ATW CLIENT", Paint.x(720), Paint.y(y - TITLE), 380 * s);
        if (playing) {
            button(BACK, "Back to Game", LEFT, y, WIDTH, press);
            y += STEP;
        }
        button(MODS, "Mods", LEFT, y, HALF, press);
        button(SETTINGS, "Settings", LEFT + HALF + GAP, y, HALF, press);
        if (playing) {
            y += STEP;
            int count = own ? 3 : 2;
            float x = 720 - (count * SIDE + (count - 1) * GAP) / 2;
            icon(ADVANCEMENTS, Icon.TROPHY, advancements, x, y, press);
            icon(STATISTICS, Icon.CHART, "Statistics", x + SIDE + GAP, y, press);
            if (own) icon(HOST, Icon.GLOBE, "Host World", x + 2 * (SIDE + GAP), y, press);
            y += STEP;
            button(LEAVE, own ? "Save and Quit to Title" : "Disconnect", LEFT, y, WIDTH, press);
        }
        String words = "Drag your HUD to move it";
        if (hint) MainMenu.footer(words, Paint.x(720) - Type.width(words, size) / 2, Paint.y(y + HINT), size, Surface.TEXT);
    }

    private static void button(int number, String label, float x, float y, float width, Page.Action press) {
        Page.button(label, x, y, width, SIDE, Surface.Size.NORMAL, 24, number == MODS, "hud " + number, button -> press.run(number));
    }

    private static void icon(int number, Icon icon, String name, float x, float y, Page.Action press) {
        boolean over = Page.area(x, y, SIDE, SIDE, button -> press.run(number));
        Surface.iconButton(icon, Paint.x(x), Paint.y(y), SIDE * Paint.s, SIDE * Paint.s, 28, "hud " + number, over);
        if (over) Page.tip(name);
    }
}

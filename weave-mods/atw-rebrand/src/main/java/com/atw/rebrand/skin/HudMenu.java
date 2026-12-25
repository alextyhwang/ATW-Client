package com.atw.rebrand.skin;

/**
 * The middle of the ATW Options screen, which Esc and Right Shift open in every version while the HUD around it can be dragged. In a world the order is
 * the one hands know from Minecraft's game menu: Back to Game on top, leaving below Mods and Settings. What is seldom wanted is below that, as icons that say their name under the pointer.
 */
final class HudMenu {
    /** The numbers press gets. */
    static final int MODS = 0, SETTINGS = 1, BACK = 2, LEAVE = 3, ADVANCEMENTS = 4, STATISTICS = 5, HOST = 6;
    private static final float WIDTH = 356, LEFT = 720 - WIDTH / 2, GAP = 12, HIGH = MainMenu.HIGH, STEP = MainMenu.STEP, SIDE = MainMenu.HIGH,
            /** Between the name and the buttons, and how far the middle of everything is above the window's. */
            BELOW = 26, LIFT = 10;
    /** The squares of the name. */
    private static final int MARK = 2;

    private HudMenu() {}

    /** The buttons, without the name above them. */
    private static float height(boolean playing) { return playing ? 3 * STEP + SIDE + MainMenu.EDGE : HIGH + MainMenu.EDGE; }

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
            float x = 720 - ((own ? 3 : 2) * (SIDE + GAP) - GAP) / 2;
            icon(ADVANCEMENTS, Icon.TROPHY, advancements, x, y, press);
            icon(STATISTICS, Icon.CHART, "Statistics", x + SIDE + GAP, y, press);
            if (own) icon(HOST, Icon.GLOBE, "Host World", x + 2 * (SIDE + GAP), y, press);
        }
        if (!hint || Room.low()) return;
        String words = "Drag your HUD to move it";
        float size = Type.of(Type.NOTE);
        MainMenu.footer(words, Paint.x(720 - Page.width(words, Type.NOTE) / 2), Paint.y(barTop() - 28), size, Surface.TEXT);
    }

    private static void button(int number, String label, float x, float y, float width, boolean main, Page.Action press) {
        Page.button(label, x, y, width, HIGH, Surface.Size.NORMAL, Type.BUTTON, main, "hud " + number, button -> press.run(number));
    }

    private static void icon(int number, Icon icon, String name, float x, float y, Page.Action press) {
        boolean over = Page.area(x, y, SIDE, SIDE, button -> press.run(number));
        Surface.iconButton(icon, Icon.LARGE, Paint.x(x), Paint.y(y), SIDE * Paint.s, SIDE * Paint.s, "hud " + number, over);
        if (over) Page.tip(name);
    }
}

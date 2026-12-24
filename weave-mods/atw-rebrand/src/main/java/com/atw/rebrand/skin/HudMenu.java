package com.atw.rebrand.skin;

/**
 * The middle of the ATW Options screen, which Esc and Right Shift open in every version while the HUD around it can be dragged: the title, Mods and
 * Settings, and in a world everything Minecraft's own game menu is for.
 */
final class HudMenu {
    /** The numbers press gets. */
    static final int MODS = 0, SETTINGS = 1, BACK = 2, LEAVE = 3, ADVANCEMENTS = 4, STATISTICS = 5, HOST = 6;
    /** What the buttons cover, for whoever has to tell a click on them from one on the HUD. */
    static final float LEFT = 483, TOP = 379, WIDTH = 474, ALONE = 61, PLAYING = 197;
    private static final float HALF = 230, SIDE = 56, GAP = 14, SECOND = TOP + 70, THIRD = SECOND + 64;

    private HudMenu() {}

    /** playing is false on the main menu, own is true in the player's own world. advancements is "Achievements" on 1.8.9. hint is whether the HUD can be dragged now. */
    static void draw(boolean playing, boolean own, String advancements, boolean hint, Page.Action press) {
        float s = Paint.s, size = Type.size(20 * s);
        Wordmark.draw("ATW CLIENT", Paint.x(720), Paint.y(296), 380 * s);
        button(MODS, "Mods", LEFT, TOP, 56, 24, Surface.Size.NORMAL, press);
        button(SETTINGS, "Settings", LEFT + HALF + GAP, TOP, 56, 24, Surface.Size.NORMAL, press);
        if (playing) {
            button(BACK, "Back to Game", LEFT, SECOND, 50, 20, Surface.Size.NORMAL, press);
            button(LEAVE, own ? "Save and Quit to Title" : "Disconnect", LEFT + HALF + GAP, SECOND, 50, 20, Surface.Size.NORMAL, press);
            int count = own ? 3 : 2;
            float x = 720 - (count * SIDE + (count - 1) * GAP) / 2;
            icon(ADVANCEMENTS, Icon.TROPHY, advancements, x, press);
            icon(STATISTICS, Icon.CHART, "Statistics", x + SIDE + GAP, press);
            if (own) icon(HOST, Icon.GLOBE, "Host World", x + 2 * (SIDE + GAP), press);
        }
        String words = "Drag your HUD to move it";
        if (hint) MainMenu.footer(words, Paint.x(720) - Type.width(words, size) / 2, Paint.y(playing ? THIRD + 82 : 460), size, Surface.TEXT);
    }

    private static void button(int number, String label, float x, float y, float height, float type, Surface.Size size, Page.Action press) {
        Page.button(label, x, y, HALF, height, size, type, number == MODS, "hud " + number, button -> press.run(number));
    }

    private static void icon(int number, Icon icon, String name, float x, Page.Action press) {
        boolean over = Page.area(x, THIRD, SIDE, SIDE, button -> press.run(number));
        Surface.iconButton(icon, Paint.x(x), Paint.y(THIRD), SIDE * Paint.s, SIDE * Paint.s, 28, "hud " + number, over);
        if (over) Page.tip(name);
    }
}

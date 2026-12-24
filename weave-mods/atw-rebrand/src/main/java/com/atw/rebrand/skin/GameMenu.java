package com.atw.rebrand.skin;

/**
 * What Esc opens in a world, the same in every version: the title and buttons of the main menu's size, with everything Minecraft's own game menu is
 * for. ATW Options leads one step further, to {@link ModsWindow}. Draw it inside Paint.at(MainMenu.SIZE, ...).
 */
final class GameMenu {
    /** The numbers press gets. */
    static final int BACK = 0, OPTIONS = 1, ADVANCEMENTS = 2, STATISTICS = 3, HOST = 4, LEAVE = 5;
    private static final float LEFT = 483, WIDTH = 474, HALF = 232, FIRST = 306, STEP = 73, HIGH = 56;

    private GameMenu() {}

    /** own is a singleplayer world of the player's; on a server there is nothing to host. advancements is "Achievements" on 1.8.9. */
    static void draw(boolean own, String advancements, Page.Action press) {
        Wordmark.draw("ATW CLIENT", Paint.x(720), Paint.y(202), 474 * Paint.s);
        button(BACK, "Back to Game", LEFT, 0, WIDTH, press);
        button(OPTIONS, "ATW Options", LEFT, 1, WIDTH, press);
        button(ADVANCEMENTS, advancements, LEFT, 2, HALF, press);
        button(STATISTICS, "Statistics", LEFT + WIDTH - HALF, 2, HALF, press);
        if (own) button(HOST, "Host World", LEFT, 3, WIDTH, press);
        button(LEAVE, own ? "Save and Quit to Title" : "Disconnect", LEFT, own ? 4 : 3, WIDTH, press);
    }

    private static void button(int number, String label, float x, int row, float width, Page.Action press) {
        Page.button(label, x, FIRST + STEP * row, width, HIGH, Surface.Size.NORMAL, 24, number == BACK, label, button -> press.run(number));
    }
}

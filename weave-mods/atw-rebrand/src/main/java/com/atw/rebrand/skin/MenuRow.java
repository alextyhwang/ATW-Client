package com.atw.rebrand.skin;

import java.util.List;

/**
 * What Minecraft's game menu is for, as a row under the options window: Back to Game, Host World, Advancements, Statistics and leaving.
 * Only in a world. The window moves up into the empty space above it, so no page gets smaller.
 */
final class MenuRow {
    /** The corners of the window itself, whose pages begin further in. */
    private static final float LEFT = 168, WIDTH = 1104, TOP = 759, HIGH = 43, GAP = 10, LAST = 262, UP = 23;
    /** 1.8.9 has achievements in this place. */
    static final String BACK = "Back to Game", HOST = "Host World", ADVANCEMENTS = "Advancements", ACHIEVEMENTS = "Achievements", STATISTICS = "Statistics", LEAVE = "Save and Quit to Title", DISCONNECT = "Disconnect";

    private MenuRow() {}

    /** Call after Paint.open and before anything of the window is drawn. */
    static void makeRoom() { Paint.down = -UP; }

    /** From left to right; the last one leaves the world and is wider. press gets the number of the button. */
    static void draw(List<String> names, Page.Action press) {
        float x = LEFT, wide = (WIDTH - LAST - GAP * (names.size() - 1)) / (names.size() - 1);
        for (int i = 0; i < names.size(); i++) {
            int index = i;
            float width = i == names.size() - 1 ? LAST : wide;
            Page.button(names.get(i), x, TOP, width, HIGH, Surface.Size.SMALL, 20, false, names.get(i), button -> press.run(index));
            x += width + GAP;
        }
    }
}

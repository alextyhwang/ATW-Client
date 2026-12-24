package com.atw.rebrand.skin;

import java.util.List;

/**
 * The left third of a mod's page: a picture, and below it what the mod does. While the pointer is on an option, that option
 * is explained there instead, with a picture of its own where there is one. The settings are on the right.
 */
final class ModSide {
    /** As wide as a card of the list, so both pages have the same columns. START is where the settings begin. */
    static final float WIDTH = ModCard.WIDTH, START = ModsWindow.LEFT + WIDTH + 15, END = ModsWindow.LEFT + ModsWindow.WIDTH, MIDDLE = (START + END) / 2;
    private static final float HIGH = 191, PAD = ModsWindow.INSET, ROOM = WIDTH - 2 * PAD, BETWEEN = 12, TEXT = ModsWindow.VIEW - HIGH - 2 * PAD;
    private static String name = "", text = "";

    private ModSide() {}

    private static float step() { return Page.leading(Type.NOTE, 22); }

    static void reset() { name = text = ""; }

    /** The option under the pointer. One without words leaves what is there. */
    static void option(String option, String words) {
        if (words == null || words.isEmpty()) { reset(); return; }
        name = option;
        text = words;
    }

    /** Called after the settings, which say what the pointer is on. */
    static void draw(String icon, ModAbout about) {
        // Between two rows the last one stays, so that the words do not flicker.
        if (!Page.over(START, ModsWindow.LIST, END - START, ModsWindow.VIEW)) reset();
        float left = ModsWindow.LEFT, top = ModsWindow.LIST, s = Paint.s;
        Page.rect(left, top, WIDTH, ModsWindow.VIEW, 0xFF2B2B2E);
        String picture = "mods/" + about.picture(name);
        int across = Math.round(WIDTH * s), down = Math.round(HIGH * s), texture = ShaderPictures.texture(picture, across, down);
        if (texture != 0) Paint.texture(texture, Math.round(Paint.x(left)), Math.round(Paint.y(top)), across, down, 0, 0, 1, 1, 0xFFFFFFFF);
        else {
            Paint.begin();
            Paint.gradient(Paint.x(left), Paint.y(top), WIDTH * s, HIGH * s, 0xFF3A3A40, 0xFF242428);
            Paint.end();
            // Empty for a moment while the picture is read.
            if (!ShaderPictures.has(picture)) Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(left + (WIDTH - 96) / 2), Paint.y(top + (HIGH - 96) / 2), 96 * s, true);
        }
        float at = top + HIGH + PAD, end = top + ModsWindow.VIEW - PAD + 6;
        if (!name.isEmpty()) {
            Page.text(Page.fit(name, 20, ROOM), left + PAD, at, 20, Surface.LIT);
            lines(ModAbout.wrap(text, 17, ROOM), left + PAD, at + 30, end, Surface.TEXT);
            return;
        }
        for (ModAbout.Part part : about.parts) {
            // A part that does not fit in a small window is left out rather than cut.
            if (at + height(part) > end) break;
            if (!part.head().isEmpty()) { Page.text(part.head(), left + PAD, at, 17, Surface.QUIET); at += step(); }
            at = lines(ModAbout.wrap(part.text(), 17, ROOM), left + PAD, at, end, Surface.TEXT) + BETWEEN;
        }
    }

    private static float lines(List<String> lines, float x, float y, float end, int color) {
        for (String line : lines) {
            if (y + 17 > end) break;
            Page.text(line, x, y, 17, color);
            y += step();
        }
        return y;
    }

    private static float height(ModAbout.Part part) { return step() * (ModAbout.wrap(part.text(), 17, ROOM).size() + (part.head().isEmpty() ? 0 : 1)) - 5; }

    /** Whether everything about a mod has room below the picture. */
    static boolean fits(ModAbout about) {
        float height = -BETWEEN;
        for (ModAbout.Part part : about.parts) height += height(part) + 5 + BETWEEN;
        return height <= TEXT + 6;
    }
}

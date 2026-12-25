package com.atw.rebrand.skin;

import java.util.List;

/**
 * The left third of a mod's page: a picture, and below it what the mod does. While the pointer is on an option, that option
 * is explained there instead, with a picture of its own where there is one. The settings are on the right.
 */
final class ModSide {
    private static final float PAD = Room.INSET, BETWEEN = 12, STEP = Page.LINE;
    private static String name = "", text = "";

    private ModSide() {}

    /** The picture is 16 by 9. A low window has room for the words only. */
    static float high() { return Room.view < 380 ? 0 : 2 * Math.round(Room.side * 9 / 32); }

    private static float room() { return Room.side - 2 * PAD; }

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
        if (!Page.over(Room.start, Room.list, Room.right - Room.start, Room.view)) reset();
        float left = Room.left, top = Room.list, s = Paint.s;
        Page.rect(left, top, Room.side, Room.view, 0xFF2B2B2E);
        String picture = "mods/" + about.picture(name);
        int across = Math.round(Room.side * s), down = Math.round(high() * s), texture = ShaderPictures.texture(picture, across, down);
        if (texture != 0) Paint.texture(texture, Math.round(Paint.x(left)), Math.round(Paint.y(top)), across, down, 0, 0, 1, 1, 0xFFFFFFFF);
        else {
            Paint.begin();
            Paint.gradient(Paint.x(left), Paint.y(top), Room.side * s, high() * s, 0xFF3A3A40, 0xFF242428);
            Paint.end();
            // Empty for a moment while the picture is read.
            if (!ShaderPictures.has(picture)) Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(left + (Room.side - 96) / 2), Paint.y(top + (high() - 96) / 2), 96 * s, true);
        }
        float at = top + high() + PAD, end = top + Room.view - PAD + 8;
        if (!name.isEmpty()) {
            Page.text(Page.fit(name, Type.ROW, room()), left + PAD, at, Type.ROW, Surface.LIT);
            lines(ModAbout.wrap(text, Type.NOTE, room()), left + PAD, at + 24, end, Surface.TEXT);
            return;
        }
        for (ModAbout.Part part : about.parts) {
            // A part that does not fit in a small window is left out rather than cut.
            if (at + height(part) > end) break;
            if (!part.head().isEmpty()) { Page.text(part.head(), left + PAD, at, Type.NOTE, Surface.QUIET); at += STEP; }
            at = lines(ModAbout.wrap(part.text(), Type.NOTE, room()), left + PAD, at, end, Surface.TEXT) + BETWEEN;
        }
    }

    private static float lines(List<String> lines, float x, float y, float end, int color) {
        for (String line : lines) {
            if (y + 14 > end) break;
            Page.text(line, x, y, Type.NOTE, color);
            y += STEP;
        }
        return y;
    }

    private static float height(ModAbout.Part part) { return STEP * (ModAbout.wrap(part.text(), Type.NOTE, room()).size() + (part.head().isEmpty() ? 0 : 1)) - 10; }

    /** Whether everything about a mod has room below the picture. */
    static boolean fits(ModAbout about) {
        float height = -BETWEEN;
        for (ModAbout.Part part : about.parts) height += height(part) + 10 + BETWEEN;
        return height <= Room.view - high() - 2 * PAD + 8;
    }
}

package com.atw.rebrand.skin;

import java.util.List;

/** One mod in the list: icon, name, what it does in a line, and its switch. The page that owns it handles the clicks. */
final class ModCard {
    static final float WIDTH = 340, HEIGHT = 110;

    String icon, name;
    ModAbout about;
    /** Only what is out of the ordinary, such as "Locked by server"; else empty. */
    String state;
    /** False when there is nothing the player should do about it. */
    boolean warns = true;
    boolean on, switchable, settings;
    /** One object per card, for its hover and its switch. */
    Object key, toggle;

    static boolean overSwitch(float x, float y, float height, boolean compact) { return Page.over(x + 254, y, 86, compact ? height : 46); }

    /** The gear below the icon leads straight to the settings. */
    static boolean overGear(float x, float y, boolean compact) { return !compact && Page.over(x, y + 74, 80, 36); }

    /** inside is whether the pointer is on the card, live is false for the one being dragged. */
    void draw(float x, float y, float height, boolean compact, boolean live, boolean inside) {
        // The card grows a little under the pointer, nothing else.
        float s = Paint.s, grow = 3 * Surface.hover(key, inside), left = Paint.x(x - grow), top = Paint.y(y - grow), wide = (WIDTH + 2 * grow) * s, tall = (height + 2 * grow) * s;
        Paint.begin();
        if (!live) Paint.softShadow(left, top + 9 * s, wide, tall, 24 * s, 0x88070612);
        Paint.rect(left, top + tall, wide, 4 * s, 0xFF19191D);
        Paint.gradient(left, top, wide, tall, 0xFF3C3C41, 0xFF313136);
        Paint.end();
        float size = compact ? 36 : 56, words = compact ? 65 : 85;
        Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(x + 16), Paint.y(compact ? y + (height - size) / 2 : y + 14), size * s, true);
        float room = (switchable ? 262 : 324) - words, type = Type.canDraw(name) ? Math.max(16, Math.min(21, 21 * (room - 4) / Page.width(name, 21))) : 21;
        Page.text(Page.fit(name, type, room), x + words, y + 19 + (21 - type) * 0.4f, type, Surface.TEXT);
        boolean overSwitch = inside && switchable && overSwitch(x, y, height, compact);
        if (switchable) Surface.toggle(Paint.x(x + 268), Paint.y(compact ? y + (height - 23) / 2 : y + 15), on, Surface.hover(toggle, on), overSwitch ? 1 : 0);
        if (compact) return;
        float[] letters = new float[1];
        List<String> rows = about.rows(324 - words, state.isEmpty() ? 3 : 2, letters);
        for (int i = 0; i < rows.size(); i++) Page.text(rows.get(i), x + words, y + 48 + 20 * i, letters[0], Surface.QUIET);
        if (!state.isEmpty()) Page.text(Page.fit(state, 14, 324 - words), x + words, y + 91, 14, warns ? 0xFFFFB45E : Surface.OFF);
        if (!inside || !settings) return;
        boolean gear = overGear(x, y, false);
        Paint.begin();
        Icon.GEAR.draw(Paint.x(x + 36), Paint.y(y + 83), 16 * s, gear ? Surface.LIT : Surface.OFF, true);
        Paint.end();
        if (gear) Page.tip("Settings");
    }
}

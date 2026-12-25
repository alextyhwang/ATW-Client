package com.atw.rebrand.skin;

import java.util.HashMap;
import java.util.Map;

/**
 * Where the parts of a setting's row are, the same for every list of settings in every version: the name from the left edge, the control up to the
 * right one, and what else there is between them. Nothing here touches its neighbor, whatever the words and the window: a slider gets shorter for a
 * long name, and a name that is still too long is cut. Design pixels.
 */
final class Columns {
    static final float ROW = 56, LEFT = Room.INSET;
    /** Between two parts, and between a value and its slider. */
    private static final float GAP = 14, VALUE = 24;
    /** Between a value and the sign for resetting. */
    static final float BESIDE = GAP / 2;
    static final float RESET = 36, SWITCH = 56, BUTTON = 200, BUTTON_HIGH = 32, ABOVE = (ROW - BUTTON_HIGH - 4) / 2, KNOB = 28;
    private static final float LONG = 268, SHORT = 72, WIDEST = 170;
    /** The button behind a control that sets something for all mods at once, and where the control ends then. */
    static final float APPLY = 84;
    /** The widest value a slider has had, so that its track does not move while the number changes. */
    private static final Map<Object, Float> VALUES = new HashMap<>();
    private static float valuesFor;
    /** The other word the row that is drawn now was found by, or empty. It stands behind the name and keeps its room as the name does. */
    private static String also = "";

    private Columns() {}

    /** Where the controls of a row end, and where one ends that has the button for all mods behind it. */
    static float right() { return Room.right - Room.INSET; }

    static float beforeApply() { return right() - APPLY - 8; }

    /** Where the arrows around a choice begin, and the middle between them. */
    static float back() { return right() - 300; }

    static float next() { return right() - 36; }

    static float chosen() { return right() - 150; }

    /** For the rows of a search: drawing is one row with this word behind its name. */
    static void also(String word, Runnable drawing) {
        also = word;
        try { drawing.run(); } finally { also = ""; }
    }

    private static float wide(String name) { return Page.wide(name, Type.ROW) + (also.isEmpty() ? 0 : GAP + Page.wide(also, Type.NOTE)); }

    /** Where the track of a slider begins that ends at end. key is any object that stands for the setting. */
    static float slider(Object key, String name, float left, String value, float end) {
        if (valuesFor != Paint.s || VALUES.size() > 2000) VALUES.clear();
        valuesFor = Paint.s;
        float wide = VALUES.merge(key, Math.max(56, Math.min(WIDEST, Page.wide(value, Type.ROW))), Math::max);
        float room = end - left - LEFT - wide(name) - 2 * GAP - RESET - wide - VALUE;
        return end - 2 * (float) Math.floor(Math.max(SHORT, Math.min(LONG, room)) / 2);
    }

    /** Draws the value in front of a track that begins at from. Returns where the sign for resetting ends, which keeps its place. */
    static float value(Object key, String value, float from, float y, int color) {
        float end = from - VALUE;
        String shown = Page.fit(value, Type.ROW, WIDEST);
        Page.line(shown, end - Page.wide(shown, Type.ROW), y + ROW / 2, Type.ROW, color);
        return end - reserved(key, shown) - BESIDE;
    }

    /** The room a value has. */
    static float reserved(Object key, String value) { return Math.min(WIDEST, Math.max(VALUES.getOrDefault(key, 56f), Page.wide(value, Type.ROW))); }

    /** The groove, and the handle at share of it, which stays inside. */
    static void track(float from, float end, float y, double share, boolean lit) {
        float s = Paint.s, middle = y + ROW / 2;
        Paint.mark("slider", "", Paint.x(from), Paint.y(middle - 12), (end - from) * s, 24 * s);
        Paint.begin();
        Paint.rect(Paint.x(from), Paint.y(middle - 6), (end - from) * s, 12 * s, 0xFF222329);
        Paint.rect(Paint.x(from), Paint.y(middle - 6), (end - from) * s, 2 * s, 0x52121317);
        Paint.end();
        Surface.raised(Paint.loose(from + (end - from - KNOB) * (float) Math.max(0, Math.min(1, share))), Paint.y(middle - 12), KNOB * s, 22 * s, Surface.Size.SWITCH, Theme.accent(), lit ? 1 : 0, false, true);
    }

    static void toggle(float end, float y, boolean on, float progress, boolean hovered) { Surface.toggle(Paint.x(end - SWITCH), Paint.y(y + ROW / 2 - 12), on, progress, hovered ? 1 : 0); }

    /** The button at the right end of a row. */
    static void button(String label, float y, boolean accent, Object key, Page.Action action) {
        Page.button(label, right() - BUTTON, y + ABOVE, BUTTON, BUTTON_HIGH, Surface.Size.SMALL, Type.NOTE, accent, key, action);
    }

    static boolean overButton(float y) { return Page.over(right() - BUTTON, y + ABOVE, BUTTON, BUTTON_HIGH); }

    static void apply(String label, float y, Object key, Page.Action action) {
        float top = y + ABOVE;
        Page.button(label, right() - APPLY, top, APPLY, BUTTON_HIGH, Surface.Size.SMALL, Type.NOTE, false, key, action);
        if (Page.over(right() - APPLY, top, APPLY, BUTTON_HIGH)) Page.tip("Set this for all mods");
    }

    /** The way back to the default, in front of a part that begins at free. Returns what is free then. */
    static float reset(float free, float y, Page.Action action) {
        Page.icon(Icon.RESET, free - RESET - 4, y + (ROW - RESET) / 2, RESET, "Reset to default", action);
        return free - RESET - 4;
    }

    /** Small words in front of a part that begins at free. Where they would push the name away, the shorter ones take their place. */
    static float note(String note, String shorter, String name, float left, float free, float y, int color) {
        if (note.isEmpty()) return free;
        float room = free - GAP - (left + LEFT + wide(name) + GAP);
        if (Page.wide(note, Type.NOTE) > room) note = shorter;
        note = Page.fit(note, Type.NOTE, Math.max(room, 60));
        float at = free - GAP - Page.wide(note, Type.NOTE);
        Page.line(note, at, y + ROW / 2, Type.NOTE, color);
        return at;
    }

    /** The name, up to what begins at free. */
    static void name(String text, float left, float y, float free) {
        String shown = Page.fit(text, Type.ROW, free - GAP - left - LEFT);
        Page.line(shown, left + LEFT, y + ROW / 2, Type.ROW, Surface.TEXT);
        if (!shown.equals(text) && Page.over(left, y, free - left, ROW)) Page.whole(text);
        float at = left + LEFT + Page.wide(shown, Type.ROW) + GAP;
        // A word that is cut explains nothing.
        if (!also.isEmpty() && shown.equals(text) && at + Page.wide(also, Type.NOTE) <= free - GAP) Page.line(also, at, y + ROW / 2, Type.NOTE, Surface.OFF);
    }

    static void heading(String text, float left, float y) { Page.text(Page.fit(text, Type.NOTE, right() - left), left, y + 8, Type.NOTE, Surface.QUIET); }
}

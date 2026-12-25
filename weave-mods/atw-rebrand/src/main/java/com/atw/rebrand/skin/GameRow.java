package com.atw.rebrand.skin;

import java.util.List;

/** One line of the Settings tab. What it does is bound where it is made, see {@link GameRows}; {@link SettingsPage} draws it. */
class GameRow {
    enum Kind { HEADING, SWITCH, CHOICE, SLIDER, KEY, BUTTON, PICK, LUNAR, MOD }

    final Kind kind;
    final String name;
    /** Names it for {@link Search}, the same in every language. Minecraft's own key where it has one. */
    String id;
    /** What it does, for the search and beside the pointer. */
    String text = "";
    /** A heading the bar leads to: its word there. */
    String part;
    /** A button's words. */
    String label = "";
    /** A button that cannot be undone asks once more. */
    boolean asks;
    /** Lunar's own options. In a list that is drawn there is one, with its row; before that, all of a section. */
    List<Object> components;
    OptionsPage.Row lunar;
    /** A mod or a setting inside one, among the results of a search. */
    FoundMods.Entry mod;
    /** Lunar's group they come from: its page passes keys only to the options of one group. */
    Object group;

    GameRow(Kind kind, String name) {
        this.kind = kind;
        this.name = name;
        id = name;
    }

    GameRow called(String key) {
        id = key;
        return this;
    }

    static GameRow heading(String name, String part) {
        GameRow row = new GameRow(Kind.HEADING, name);
        row.part = part;
        return row;
    }

    GameRow says(String words) {
        text = words;
        return this;
    }

    boolean heading() { return kind == Kind.HEADING || lunar != null && lunar.heading(); }

    float height() { return lunar != null ? lunar.height() : kind == Kind.HEADING ? 26 : OptionsPage.ROW; }

    /** What the last search said about it; everything fits an empty one. */
    Search.Hit hit;

    boolean fits(Search search) { return (hit = search.fit(id, name, text)) != null; }

    /** For {@link Search#sorted}: the group, the headings in it, and the settings with what is below them. */
    int level() { return kind == Kind.HEADING ? 0 : lunar == null ? 2 : lunar.heading() ? 1 : 2 + lunar.depth(); }

    int rank() { return hit == null || heading() ? Integer.MAX_VALUE : hit.rank(); }

    // What the kinds need. A row fills in its own.

    boolean on() { return false; }

    void flip() {}

    String value() { return ""; }

    void step(int by) {}

    /** Where a slider stands, from 0 to 1. */
    double share() { return 0; }

    /** While it is dragged, and once more with done when it is let go. */
    void share(double to, boolean done) {}

    /** What a slider's field begins with, see {@link Numbers#field}; null where nothing can be typed. */
    String digits() { return null; }

    /** A number in the unit the value is shown in. What is out of range becomes the nearest there is. */
    void type(double number) {}

    /** A key as Minecraft counts them: a mouse button is 100 less than its number, 0 is none. */
    void bind(int code) {}

    boolean clash() { return false; }

    void press() {}

    /** False shows the way back to the default. */
    boolean plain() { return true; }

    void reset() {}

    /** False while it cannot be changed; note then says why. */
    boolean enabled() { return true; }

    String note() { return ""; }
}

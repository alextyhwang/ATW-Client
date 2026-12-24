package com.atw.rebrand.skin;

import java.util.List;

/** One line of the Settings tab. What it does is bound where it is made, see {@link GameRows}; {@link SettingsPage} draws it. */
class GameRow {
    enum Kind { HEADING, SWITCH, CHOICE, SLIDER, KEY, BUTTON, PICK, LUNAR }

    final Kind kind;
    final String name;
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
    /** Lunar's group they come from: its page passes keys only to the options of one group. */
    Object group;

    GameRow(Kind kind, String name) {
        this.kind = kind;
        this.name = name;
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

    boolean matches(String wanted) { return (name + "\n" + text).toLowerCase(java.util.Locale.ROOT).contains(wanted); }

    // What the kinds need. A row fills in its own.

    boolean on() { return false; }

    void flip() {}

    String value() { return ""; }

    void step(int by) {}

    /** Where a slider stands, from 0 to 1. */
    double share() { return 0; }

    /** While it is dragged, and once more with done when it is let go. */
    void share(double to, boolean done) {}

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

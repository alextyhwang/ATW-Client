package com.atw.modern.game;

/** One setting of Minecraft or of a speed mod, as a row of the Settings tab needs it: what it shows and what a click does. Which methods count depends on its kind. */
public abstract class Setting {
    /** PICK is one of many, such as a language. */
    public enum Kind { SWITCH, CHOICE, SLIDER, KEY, TEXT, PICK, BUTTON }

    public final Kind kind;
    /** Names the setting in every language, such as "options.fov". */
    public final String id;
    public final String name;

    protected Setting(Kind kind, String id, String name) {
        this.kind = kind;
        this.id = id;
        this.name = name;
    }

    /** What it does, or why it cannot be used now. */
    public String text() { return ""; }

    /** A word beside the control, such as "After a restart". */
    public String note() { return ""; }

    /** False while something else has to be set first. */
    public boolean usable() { return true; }

    public boolean on() { return false; }

    public void flip() {}

    public String value() { return ""; }

    public void step(int by) {}

    /** Where the handle of a slider is, 0 to 1. */
    public double share() { return 0; }

    /** done is false while the slider is still in the hand. */
    public void slide(double share, boolean done) {}

    /** What stands in a slider's field when somebody begins to type a number, or null where that cannot be done. See {@link com.atw.rebrand.skin.Numbers}. */
    public String digits() { return null; }

    /** A number in the unit of value. What is out of range becomes the nearest there is. */
    public void type(double number) {}

    /** Whether it is as Minecraft comes, or nobody knows how that was. */
    public boolean plain() { return true; }

    public void reset() {}

    /** Other settings with the same key, or empty. */
    public String clash() { return ""; }

    /** key is Minecraft's own object for a key or a mouse button; null clears it. */
    public void bind(Object key) {}

    /** Stands in the empty field of a TEXT. */
    public String hint() { return "Type here"; }

    /** What is typed into the field of a TEXT. */
    public void write(String words) {}

    /** Also what a PICK does. */
    public void press() {}

    /** A row with a button, mostly to a page of Minecraft's. */
    public static Setting button(String id, String name, String label, String text, Runnable press) {
        return new Setting(Kind.BUTTON, id, name) {
            @Override public String value() { return label; }

            @Override public String text() { return text; }

            @Override public void press() { press.run(); }
        };
    }
}

package com.atw.rebrand.skin;

import java.util.function.DoubleConsumer;

/**
 * The value beside a slider, which a click turns into a field: the number is selected, Enter or a click elsewhere takes what was typed, and Escape or something that is no number leaves
 * the slider as it was. The same in both games; there is one at a time. What the number means, and what is nearest to it, is up to the setting.
 */
final class NumberBox {
    private static final float VALUE = 24, AROUND = 6, HIGH = 32;
    static final TextBox BOX = new TextBox();
    private static Object key;
    private static DoubleConsumer take;
    /** Where the field is, in real pixels, and what stood in it first. */
    private static float left, top, right, bottom;
    private static String first = "";

    private NumberBox() {}

    static boolean open() { return key != null && BOX.focused(); }

    static boolean open(Object of) { return open() && key.equals(of); }

    /** number is what stands in the field. */
    static void begin(Object of, String number, DoubleConsumer then) {
        finish();
        key = of;
        take = then;
        first = number;
        left = top = right = bottom = 0;
        BOX.edit(number);
    }

    /** Takes what was typed. */
    static void finish() {
        if (!open()) { key = null; return; }
        String typed = BOX.text();
        DoubleConsumer then = take;
        cancel();
        double number = Numbers.read(typed);
        // Words are rounded, so an untouched number is not the value itself.
        if (!Double.isNaN(number) && !typed.equals(first)) then.accept(number);
    }

    /** True if there was a field. */
    static boolean cancel() {
        boolean was = open();
        if (was) BOX.focus(false);
        key = null;
        take = null;
        return was;
    }

    /** Every key belongs to the field while there is one. Escape is the game's own number for it, enter whether it is one of the two. */
    static void typed(char letter, int code, boolean escape, boolean enter) {
        if (escape) cancel();
        else if (enter) finish();
        else BOX.key(letter, code);
    }

    /** Before a click does anything else. */
    static void clicked() {
        if (open() && !(Page.mouseX >= left && Page.mouseX < right && Page.mouseY >= top && Page.mouseY < bottom)) finish();
    }

    /**
     * Draws the value in front of a track that begins at from, or the field in its place, and returns where the sign for resetting ends. number is null for a slider without numbers.
     * before runs before the field opens, for the sound and for whatever else is typed in now.
     */
    static float value(Object of, String value, String number, float from, float y, DoubleConsumer then, Runnable before) {
        if (number == null) return Columns.value(of, value, from, y, Surface.TEXT);
        float end = from - VALUE, wide = Columns.reserved(of, value), at = y + (Columns.ROW - HIGH) / 2;
        boolean typing = open(of), over = Page.area(end - wide - AROUND, at, wide + 2 * AROUND, HIGH, typing ? button -> BOX.focus(true) : button -> { before.run(); begin(of, number, then); });
        if (!typing) {
            if (over) {
                field(end, wide, at, 0xFF2B2B2E, 0xFF45454B);
                Page.tip("Type a number");
            }
            return Columns.value(of, value, from, y, over ? Surface.LIT : Surface.TEXT);
        }
        left = Paint.x(end - wide - AROUND);
        right = Paint.x(end + AROUND);
        top = Paint.y(at);
        bottom = Paint.y(at + HIGH);
        field(end, wide, at, 0xFF17171A, 0xFF000000 | Theme.accent().middle);
        // At the right end as the value was, so nothing jumps.
        float words = Math.min(wide, Page.wide(BOX.text(), Type.ROW) + 4);
        BOX.draw(end - words, Page.top(y + Columns.ROW / 2, Type.ROW), words, Type.ROW, false);
        return end - wide - Columns.BESIDE;
    }

    private static void field(float end, float wide, float at, int color, int line) {
        Page.rect(end - wide - AROUND, at, wide + 2 * AROUND, HIGH, color);
        Page.rect(end - wide - AROUND, at + HIGH - 2, wide + 2 * AROUND, 2, line);
    }
}

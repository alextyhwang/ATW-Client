package com.atw.rebrand.skin;

import com.atw.rebrand.skin.TextLine.Move;
import org.lwjgl.input.Mouse;

/** A field to type in, on every page and in both games. {@link TextLine} edits, {@link TextKeys} knows the keys of this game, and this draws it and hears the mouse. */
final class TextBox {
    private static final long TWICE = 400_000_000L, CREEP = 30_000_000L;
    /** The field that has the caret now, or null. */
    private static TextBox current;
    private static final TextLine.Clip CLIP = new TextLine.Clip() {
        @Override public String get() { return TextKeys.clipboard(); }
        @Override public void set(String text) { TextKeys.clipboard(text); }
    };
    private final TextLine line = new TextLine(TextKeys.MAC);
    private boolean focused, pressed, held;
    /** The first letter in view, and when the caret last did something, so that it does not blink away right then. */
    private int from, times;
    private long clicked = System.nanoTime() - TWICE, crept, awake;
    private float clickedAt;

    String text() { return line.text(); }

    void clear() { set(""); }

    void set(String words) { line.set(words); }

    boolean focused() { return focused; }

    /** Whether the player is writing somewhere. */
    static boolean typing() { return current != null; }

    /** Another page is shown, and the field of the last one with it is gone. */
    static void leave() {
        if (current != null) current.focus(false);
    }

    /** Escape first ends the typing. True when there was some. */
    static boolean escape() {
        boolean typing = current != null;
        leave();
        return typing;
    }

    /** With these words, all of them selected: the first letter takes their place. */
    void edit(String words) {
        set(words);
        focus(true, false);
        line.all();
    }

    /** From a click on the field, too: the caret goes to the pointer with the next frame. */
    void focus(boolean on) { focus(on, on && TextKeys.clicking()); }

    private void focus(boolean on, boolean clicked) {
        if (on) pressed = clicked;
        else { line.drop(); held = false; }
        if (on && current != null && current != this) current.focus(false);
        if (on != focused) awake = System.nanoTime();
        focused = on;
        if (on) current = this;
        else if (current == this) current = null;
        TextKeys.listen(this, on);
    }

    /** typed is 0 or the letter, code the key or 0, both as this game counts them. */
    void key(char typed, int code) {
        awake = System.nanoTime();
        boolean shift = TextKeys.shift(), command = TextKeys.command();
        Move how = TextKeys.MAC && command ? Move.END : TextKeys.word() ? Move.WORD : Move.LETTER;
        TextKeys.Key key = TextKeys.key(code);
        if (key == null) {
            if (!command) line.type(String.valueOf(typed), awake);
            return;
        }
        switch (key) {
            case DONE -> focus(false);
            case BACK -> line.erase(-1, how);
            case DELETE -> line.erase(1, how);
            case LEFT -> line.move(-1, how, shift);
            case RIGHT -> line.move(1, how, shift);
            case HOME -> line.move(-1, Move.END, shift);
            case END -> line.move(1, Move.END, shift);
            default -> {
                if (!command) line.type(String.valueOf(typed), awake);
                else if (key == TextKeys.Key.A) line.all();
                else if (key == TextKeys.Key.C || key == TextKeys.Key.X) line.copy(CLIP, key == TextKeys.Key.X);
                else if (key == TextKeys.Key.V) line.paste(CLIP);
                else if (key == TextKeys.Key.Z && !shift) line.undo();
                else if (key == TextKeys.Key.Z || !TextKeys.MAC) line.redo();
            }
        }
    }

    /** hidden shows a star for each letter. */
    void draw(float x, float y, float room, float type, boolean hidden) {
        line.hidden = hidden;
        String text = hidden ? "*".repeat(text().length()) : text();
        mouse(text, x, room, type);
        int caret = line.caret(), other = line.other();
        from = view(text, caret, from, room, type);
        int to = text.length();
        while (to > from && Page.wide(text.substring(from, to), type) > room) to--;
        String visible = text.substring(from, to);
        float s = Paint.s, size = Type.of(type), start = Paint.x(x);
        if (caret != other) {
            float a = start + part(visible, Math.min(caret, other) - from, type) * s, b = start + part(visible, Math.max(caret, other) - from, type) * s;
            // Every letter ends with a gap of an eighth of its size; the same gap goes in front.
            Page.mark(a - size / Type.GRID, b - a + size / Type.GRID, y, type, 5, 0xB0000000 | Theme.accent().middle);
        }
        if (!visible.isEmpty()) Page.text(visible, x, y, type, Surface.TEXT);
        if (focused && (System.nanoTime() - awake) / 500_000_000L % 2 == 0)
            Page.mark(Math.round(start + part(visible, caret - from, type) * s), Math.max(1, Math.round(2 * s)), y, type, 3, Surface.TEXT);
    }

    private void mouse(String text, float x, float room, float type) {
        if (!focused) { pressed = held = false; return; }
        long now = System.nanoTime();
        float pointer = (Page.mouseX - Paint.x(x)) / Paint.s;
        if (pressed) {
            pressed = false;
            held = true;
            times = now - clicked < TWICE && Math.abs(pointer - clickedAt) < 6 ? times + 1 : 1;
            clicked = now;
            clickedAt = pointer;
            awake = now;
            line.press(index(text, pointer, type), times, TextKeys.shift());
        } else if (held && Mouse.isButtonDown(0)) {
            boolean left = pointer < 0 && from > 0, right = pointer > room;
            if (Math.abs(pointer - clickedAt) < 3 && !left && !right || times >= 3) return;
            clickedAt = Float.NEGATIVE_INFINITY;
            // Beyond the edge the text comes along, letter by letter.
            if (left || right) {
                if (now - crept < CREEP) return;
                crept = now;
                line.drag(line.caret() + (left ? -1 : 1));
            } else line.drag(index(text, pointer, type));
            awake = now;
        } else held = false;
    }

    /** The gap between two letters that is nearest to the pointer. */
    private int index(String text, float pointer, float type) {
        int best = from;
        float near = Math.abs(pointer);
        for (int i = from + 1; i <= text.length(); i++) {
            float away = Math.abs(pointer - Page.wide(text.substring(from, i), type));
            if (away > near) break;
            near = away;
            best = i;
        }
        return best;
    }

    /** The first letter to show, so that the caret is in view and the field is full when the text is long enough. */
    private static int view(String text, int caret, int from, float room, float type) {
        from = Math.min(from, caret);
        while (from < caret && Page.wide(text.substring(from, caret), type) > room - 4) from++;
        while (from > 0 && Page.wide(text.substring(from - 1), type) <= room - 4) from--;
        return from;
    }

    private static float part(String text, int end, float type) { return Page.wide(text.substring(0, Math.max(0, Math.min(text.length(), end))), type); }
}

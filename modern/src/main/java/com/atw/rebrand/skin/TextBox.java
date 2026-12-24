package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;

/** One line of typing with a caret and a selection, as Minecraft's own fields have. Codes are GLFW's. */
final class TextBox {
    private static final int BACKSPACE = 259, DELETE = 261, RIGHT = 262, LEFT = 263, HOME = 268, END = 269, ESCAPE = 256, ENTER = 257, MOST = 100;
    private String text = "";
    private boolean focused, hidden;
    /** The field that has the caret now, or null. */
    private static TextBox current;
    /** The selection lies between the two; without one they are equal. */
    private int caret, other;

    String text() { return text; }

    void clear() { text = ""; caret = other = 0; }

    boolean focused() { return focused; }

    /** Whether the player is writing somewhere. */
    static boolean typing() { return current != null; }

    /** Another page is shown, and the field of the last one with it is gone. */
    static void leave() { current = null; }

    void focus(boolean on) {
        focused = on;
        if (on) current = this;
        else if (current == this) current = null;
        if (!on) other = caret;
        // The window itself goes on listening.
        if (on || !(Mc.screen() instanceof ModsWindow)) Mc.typing(this, on);
    }

    void key(char typed, int code) {
        if (code == 0) { if (typed >= ' ' && typed != 127) insert(String.valueOf(typed)); return; }
        boolean shift = Mc.down(340) || Mc.down(344), command = Mc.down(341) || Mc.down(345) || Mc.down(343) || Mc.down(347);
        switch (code) {
            case ESCAPE, ENTER -> focus(false);
            case BACKSPACE, DELETE -> {
                if (caret == other) other = code == DELETE ? Math.min(text.length(), caret + 1) : command ? 0 : Math.max(0, caret - 1);
                insert("");
            }
            case LEFT -> go(!shift && caret != other ? Math.min(caret, other) : command ? 0 : caret - 1, shift);
            case RIGHT -> go(!shift && caret != other ? Math.max(caret, other) : command ? text.length() : caret + 1, shift);
            case HOME -> go(0, shift);
            case END -> go(text.length(), shift);
            default -> { if (command) command(code); }
        }
    }

    private void command(int code) {
        if (code == 'A') { other = 0; caret = text.length(); }
        else if (code == 'V') insert(Mc.clipboard().replaceAll("[\\p{Cntrl}\u00a7]", ""));
        else if ((code == 'C' || code == 'X') && caret != other && !hidden) {
            Mc.clipboard(text.substring(Math.min(caret, other), Math.max(caret, other)));
            if (code == 'X') insert("");
        }
    }

    private void go(int to, boolean selecting) {
        caret = Math.max(0, Math.min(text.length(), to));
        if (!selecting) other = caret;
    }

    /** In place of the selection. */
    private void insert(String words) {
        int from = Math.min(caret, other), to = Math.max(caret, other);
        words = words.substring(0, Math.min(words.length(), Math.max(0, MOST - text.length() + to - from)));
        text = text.substring(0, from) + words + text.substring(to);
        caret = other = from + words.length();
    }

    /** hidden shows a star for each letter. */
    void draw(float x, float y, float room, float size, boolean hidden) {
        this.hidden = hidden;
        ModsWindow.typed(hidden ? "*".repeat(text.length()) : text, caret, other, focused, x, y, room, size);
    }
}

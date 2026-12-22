package com.atw.rebrand.skin;

/** One line of typing, with the caret at its end. */
final class TextBox {
    private static final int BACKSPACE = 259, ESCAPE = 256, ENTER = 257;
    private String text = "";
    private boolean focused;

    String text() { return text; }

    void clear() { text = ""; }

    boolean focused() { return focused; }

    void focus(boolean on) { focused = on; }

    void key(char typed, int code) {
        if (code == BACKSPACE && !text.isEmpty()) text = text.substring(0, text.length() - 1);
        else if (code == ESCAPE || code == ENTER) focused = false;
        else if (typed >= ' ' && typed != 127 && text.length() < 100) text += typed;
    }

    void draw(float x, float y, float room, float size, boolean hidden) {
        String shown = hidden ? "*".repeat(text.length()) : text;
        ModsWindow.typed(shown, shown.length(), shown.length(), focused, x, y, room, size);
    }
}

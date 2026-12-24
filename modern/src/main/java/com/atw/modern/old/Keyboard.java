package com.atw.modern.old;

/** The key being handed out. Codes are GLFW's; a typed letter has code 0. */
public final class Keyboard {
    public static final int KEY_UP = 265, KEY_DOWN = 264, KEY_BACK = 259, KEY_DELETE = 261;
    public static char letter;
    public static int key;
    /** Shift 1, Ctrl 2, Alt 4 and Cmd or Windows 8, as the event itself says, or 0. */
    public static int held;
    /** The same key as an object of the game's, which also knows keys without a number of GLFW's. */
    public static Object game;

    private Keyboard() {}

    public static char getEventCharacter() {
        return letter;
    }

    public static int getEventKey() {
        return key;
    }

    public static boolean isKeyDown(int code) {
        return com.atw.modern.game.Mc.down(code);
    }
}

package com.atw.modern.old;

/** The key being handed out. Codes are GLFW's; a typed letter has code 0. */
public final class Keyboard {
    public static final int KEY_BACK = 259, KEY_DELETE = 261;
    public static char letter;
    public static int key;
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

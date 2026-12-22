package com.atw.modern.old;

/** The key being handed out. Codes are GLFW's; a typed letter has code 0. */
public final class Keyboard {
    public static char letter;
    public static int key;

    private Keyboard() {}

    public static char getEventCharacter() {
        return letter;
    }

    public static int getEventKey() {
        return key;
    }
}

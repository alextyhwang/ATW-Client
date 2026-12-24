package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.old.Keyboard;
import com.atw.modern.old.Mouse;

/** The keys of the newer versions for {@link TextBox}. Codes are GLFW's; {@link Mc} knows what each version makes of them. */
final class TextKeys {
    enum Key { DONE, BACK, DELETE, LEFT, RIGHT, HOME, END, A, C, X, V, Z, Y }

    static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");

    private TextKeys() {}

    static Key key(int code) {
        return switch (code) {
            case 256, 257, 335 -> Key.DONE;
            case 259 -> Key.BACK;
            case 261 -> Key.DELETE;
            case 263 -> Key.LEFT;
            case 262 -> Key.RIGHT;
            case 268 -> Key.HOME;
            case 269 -> Key.END;
            case 265 -> MAC ? Key.HOME : null;
            case 264 -> MAC ? Key.END : null;
            default -> code < 'A' || code > 'Z' && code != ';' && code != '\'' ? null : switch (letter(code)) {
                case 'A' -> Key.A;
                case 'C' -> Key.C;
                case 'X' -> Key.X;
                case 'V' -> Key.V;
                case 'Z' -> Key.Z;
                case 'Y' -> MAC ? null : Key.Y;
                default -> null;
            };
        };
    }

    /** By the letter on the key, which other keyboards have elsewhere. Where it is none of ours, as in Russian, by the place. */
    private static char letter(int code) {
        String name = Mc.keyName(code);
        char letter = name.length() == 1 ? Character.toUpperCase(name.charAt(0)) : 0;
        return letter >= 'A' && letter <= 'Z' ? letter : (char) code;
    }

    /** By the key event, or by the key itself, whose twin on the right is four further. */
    private static boolean held(int bit, int key) { return (Keyboard.held & bit) != 0 || Mc.down(key) || Mc.down(key + 4); }

    static boolean shift() { return held(1, 340); }

    private static boolean control() { return held(2, 341); }

    private static boolean alt() { return held(4, 342); }

    /** Cmd on the Mac, Ctrl elsewhere. AltGr is Ctrl and Alt on Windows, and types signs. */
    static boolean command() { return MAC ? held(8, 343) : control() && !alt(); }

    static boolean word() { return MAC ? alt() : control(); }

    /** Whether this comes from a press of the left button. */
    static boolean clicking() { return Mouse.isButtonDown(0); }

    static String clipboard() { return Mc.clipboard(); }

    static void clipboard(String text) { Mc.clipboard(text); }

    /** The window itself goes on listening for letters. */
    static void listen(TextBox box, boolean on) { if (on || !(Mc.screen() instanceof ModsWindow)) Mc.typing(box, on); }
}

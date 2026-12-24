package com.atw.rebrand.skin;

import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** The keys of 1.8.9 for {@link TextBox}. Codes are LWJGL 2's. */
public final class TextKeys {
    enum Key { DONE, BACK, DELETE, LEFT, RIGHT, HOME, END, A, C, X, V, Z, Y }

    static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");

    private TextKeys() {}

    static Key key(int code) {
        return switch (code) {
            case Keyboard.KEY_ESCAPE, Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> Key.DONE;
            case Keyboard.KEY_BACK -> Key.BACK;
            case Keyboard.KEY_DELETE -> Key.DELETE;
            case Keyboard.KEY_LEFT -> Key.LEFT;
            case Keyboard.KEY_RIGHT -> Key.RIGHT;
            case Keyboard.KEY_HOME -> Key.HOME;
            case Keyboard.KEY_END -> Key.END;
            case Keyboard.KEY_UP -> MAC ? Key.HOME : null;
            case Keyboard.KEY_DOWN -> MAC ? Key.END : null;
            // By the letter on the key, which other keyboards have elsewhere. With Ctrl there is none, so there it is the place.
            default -> switch (letter(code)) {
                case 'a' -> Key.A;
                case 'c' -> Key.C;
                case 'x' -> Key.X;
                case 'v' -> Key.V;
                case 'z' -> Key.Z;
                case 'y' -> MAC ? null : Key.Y;
                default -> null;
            };
        };
    }

    private static char letter(int code) {
        char typed = Character.toLowerCase(Keyboard.getEventCharacter());
        if (MAC && command() && typed >= 'a' && typed <= 'z') return typed;
        return switch (code) {
            case Keyboard.KEY_A -> 'a';
            case Keyboard.KEY_C -> 'c';
            case Keyboard.KEY_X -> 'x';
            case Keyboard.KEY_V -> 'v';
            case Keyboard.KEY_Z -> 'z';
            case Keyboard.KEY_Y -> 'y';
            default -> 0;
        };
    }

    /** Shift, Ctrl, Alt and Cmd as the key events told of them, and when. */
    private static final boolean[] DOWN = new boolean[256];
    private static final long[] TOLD = new long[256];
    private static final long LATE = 300_000_000L;

    /** Before a screen hears of a key. */
    public static void event() {
        int key = Keyboard.getEventKey();
        if (key <= 0 || key >= DOWN.length) return;
        DOWN[key] = Keyboard.getEventKeyState();
        TOLD[key] = System.nanoTime();
    }

    /** As it was when the key of now was pressed. Without a word of it for a while, as after another window was in front, it is as the keyboard says. */
    private static boolean held(int key) { return System.nanoTime() - TOLD[key] < LATE ? DOWN[key] : Keyboard.isKeyDown(key); }

    static boolean shift() { return held(Keyboard.KEY_LSHIFT) || held(Keyboard.KEY_RSHIFT); }

    private static boolean control() { return held(Keyboard.KEY_LCONTROL) || held(Keyboard.KEY_RCONTROL); }

    private static boolean alt() { return held(Keyboard.KEY_LMENU) || held(Keyboard.KEY_RMENU); }

    /** Cmd on the Mac, Ctrl elsewhere. AltGr is Ctrl and Alt on Windows, and types signs. */
    static boolean command() { return MAC ? held(Keyboard.KEY_LMETA) || held(Keyboard.KEY_RMETA) : control() && !alt(); }

    static boolean word() { return MAC ? alt() : control(); }

    /** Whether this comes from a press of the left button. */
    static boolean clicking() { return Mouse.isButtonDown(0) || Mouse.getEventButton() == 0 && Mouse.getEventButtonState(); }

    static String clipboard() { return GuiScreen.getClipboardString(); }

    static void clipboard(String text) { GuiScreen.setClipboardString(text); }

    /** Held keys repeat while somebody types. */
    static void listen(TextBox box, boolean on) { if (on) Keyboard.enableRepeatEvents(true); }

    /** Lunar's own fields wait for the signs Ctrl makes of letters. Cmd makes none, so they get them from here. */
    public static char forLunar(char typed) {
        if (!MAC || !command()) return typed;
        int at = "acvx".indexOf(Character.toLowerCase(typed));
        return at < 0 ? typed : (char) (Character.toLowerCase(typed) - 'a' + 1);
    }
}

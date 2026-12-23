package com.atw.modern.old;

/** The pointer in real pixels, y counted from the bottom as LWJGL 2 did. The screens keep it up to date. */
public final class Mouse {
    public static float x, y;
    public static boolean left;

    private Mouse() {}

    public static int getX() {
        return Math.round(x);
    }

    public static int getY() {
        return Math.round(Display.getHeight() - 1 - y);
    }

    public static boolean isButtonDown(int button) {
        return button == 0 && left;
    }
}

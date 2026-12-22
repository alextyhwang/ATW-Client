package com.atw.modern.old;

import com.atw.modern.game.Mc;

public final class Display {
    public record Mode(int getWidth, int getHeight) {
        public int width() {
            return getWidth;
        }
    }

    private Display() {}

    public static int getWidth() {
        return Math.max(1, Mc.mc().getWindow().getWidth());
    }

    public static int getHeight() {
        return Math.max(1, Mc.mc().getWindow().getHeight());
    }

    public static boolean isActive() {
        return Mc.mc().isWindowActive();
    }

    /** Closing goes through the game's own code here. */
    public static boolean isCloseRequested() {
        return false;
    }
}

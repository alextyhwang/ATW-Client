package com.atw.modern.old;

import com.atw.modern.game.FirstFrames;
import com.atw.modern.game.Mc;

public final class Display {
    public record Mode(int getWidth, int getHeight) {
        public int width() {
            return getWidth;
        }
    }

    private Display() {}

    public static int getWidth() {
        var window = Mc.mc().getWindow();
        return Math.max(1, window == null ? FirstFrames.width : window.getWidth());
    }

    public static int getHeight() {
        var window = Mc.mc().getWindow();
        return Math.max(1, window == null ? FirstFrames.height : window.getHeight());
    }

    public static boolean isActive() {
        return Mc.mc().isWindowActive();
    }

    /** Closing goes through the game's own code here. */
    public static boolean isCloseRequested() {
        return false;
    }
}

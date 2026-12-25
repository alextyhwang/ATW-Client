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

    private static final float PRETENDED = Float.parseFloat(System.getProperty("atw.pointScale", "0"));

    /** Real pixels for a point: the picture is that much larger than what the system calls the window's size. */
    public static float scale() {
        if (PRETENDED > 0) return PRETENDED;
        var window = Mc.mc().getWindow();
        float wide = window == null ? FirstFrames.width : window.getWidth(), points = window == null ? FirstFrames.points : window.getScreenWidth();
        return points <= 0 ? 1 : Math.max(1, Math.round(wide / points * 2) / 2f);
    }

    public static boolean isActive() {
        return Mc.mc().isWindowActive();
    }

    /** Closing goes through the game's own code here. */
    public static boolean isCloseRequested() {
        return false;
    }
}

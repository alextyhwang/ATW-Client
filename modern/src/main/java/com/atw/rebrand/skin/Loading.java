package com.atw.rebrand.skin;

import com.atw.modern.Atw;
import com.atw.modern.game.Canvas;
import com.atw.modern.old.Minecraft;

/** The startup screen: title, the same words as in the launcher's window, and how far along it is. */
public final class Loading {
    static float done;
    private static float counted;
    static long lastDrawn;
    private static String text = Show.PLAIN;
    private static boolean taken;
    private static boolean told;
    private static boolean later;
    private static float base = -1;
    /** What the game is busy with, from {@link com.atw.modern.game.Steps}. No player reads it: the launcher learns from it how long a start takes. */
    private static volatile String step = "";

    private Loading() {}

    public static void step(String words) { step = words; }

    /** Only counts, for the launcher's bar, while its window hides ours. False when ours can be seen. */
    public static synchronized boolean hidden(float progress) {
        if (!Show.covered()) return false;
        count(progress);
        return true;
    }

    private static void count(float progress) {
        if (base < 0) base = Show.base();
        counted = Math.max(counted, base + (1 - base) * Math.max(0, Math.min(1, progress)));
        lastDrawn = System.nanoTime();
        done = later ? counted : Math.max(done, Math.max(counted, Show.bar()));
        Show.loading(counted, counted >= 0.98f ? "Almost there" : step.isEmpty() ? "Loading Minecraft" : step);
    }

    /** Over the game's own startup picture. progress is what the game has loaded, 0 to 1. */
    public static boolean draw(Canvas canvas, float progress) {
        try {
            com.atw.modern.feature.Selftest.fail(new Loading());
            Minecraft.canvas = canvas;
            Paint.open();
            try {
                float s = Paint.s;
                count(progress);
                Backdrop.arriving(done);
                Wordmark.draw(Wordmark.NAME, Paint.x(720), Paint.y(Room.NAME), Room.MARK);
                track();
                float bar = Room.bar() * s * done;
                if (bar >= 1) Surface.raised(Paint.x(720 - Room.bar() / 2), Paint.y(Room.TRACK + 6), Math.max(16 * s, bar), Room.BAR_HIGH * s, Surface.Size.SWITCH, Theme.accent(), 0, false, true);
                footer();
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            // On the first frames there is no game to draw with yet; whoever asked paints them plain then.
            if (!told) Atw.log("Loading screen: " + error);
            told = true;
            return false;
        }
    }

    /**
     * Before the first main menu, which takes over from our loading screen however long ago its last
     * picture was. If the game never drew one, the launcher still shows its own instead.
     */
    static void missed() {
        if (taken) return;
        taken = true;
        if (lastDrawn == 0) {
            if (!Show.present()) return;
            done = 1;
        }
        // Not when a server was joined first and left much later.
        if (lastDrawn == 0 || System.nanoTime() - lastDrawn < 60_000_000_000L) lastDrawn = System.nanoTime();
    }

    /** Loading later on, such as new resource packs: from the start, and not the launcher's business. */
    public static void again() {
        done = counted = 0;
        base = 0;
        later = true;
    }

    static void track() {
        text = later ? Show.PLAIN : Show.line();
        String percent = Math.round(done * 100) + "%";
        float s = Paint.s, x = Paint.x(720 - Room.track / 2), size = Type.of(Type.ROW), y = Paint.y(Room.WORDS), end = x + (Room.track - Page.width(percent, Type.ROW)) * s;
        Paint.begin();
        // The launcher draws the same behind the words (launchshow.cpp).
        Paint.gradient(x, Paint.y(Room.TRACK - 34), Room.track * s, 22 * s, 0x00121216, 0xD0121216);
        Paint.gradient(x, Paint.y(Room.TRACK - 12), Room.track * s, 12 * s, 0xD0121216, 0xE5121216);
        Paint.end();
        Type.draw(text, size, x, y, 0xFFFFFFFF, 2 * s, Surface.DROP);
        // Letters are never too small to read, so a tiny window may have no room for both.
        if (end >= x + Type.width(text, size) + size) Type.draw(percent, size, end, y, 0xFFFFFFFF, 2 * s, Surface.DROP);
        Paint.begin();
        Paint.rect(x, Paint.y(Room.TRACK + 2), Room.track * s, 28 * s, 0x20FFFFFF);
        Paint.rect(x, Paint.y(Room.TRACK), Room.track * s, 28 * s, 0xFF121216);
        Paint.end();
    }

    /** Where the main menu then has its own, in the same letters. */
    static void footer() {
        MainMenu.footer("Minecraft " + MainMenu.version(), MainMenu.corner(32), MainMenu.bottom(758), Type.of(Type.ROW), Surface.TEXT);
    }
}

package com.atw.rebrand.skin;

import com.atw.modern.Atw;
import com.atw.modern.game.Canvas;
import com.atw.modern.old.Minecraft;

/** The startup screen: title, what is loading, and how far along it is. */
public final class Loading {
    static float done;
    static long lastDrawn;
    private static String text = "Loading";
    private static boolean taken;
    private static boolean told;
    private static float base = -1;
    /** What the game is busy with, from {@link com.atw.modern.game.Steps}. */
    private static volatile String step = "";

    private Loading() {}

    public static void step(String words) { step = words; }

    /** Only counts, for the launcher's bar, while its window hides ours. False when ours can be seen. */
    public static synchronized boolean hidden(float progress) {
        if (!Show.covered()) return false;
        count(progress);
        Show.loading(done, text);
        return true;
    }

    private static void count(float progress) {
        if (base < 0) base = Show.base();
        done = Math.max(done, base + (1 - base) * Math.max(0, Math.min(1, progress)));
        lastDrawn = System.nanoTime();
        text = done >= 0.98f ? "Almost there" : step.isEmpty() ? "Loading Minecraft" : step;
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
                Wordmark.draw("ATW CLIENT", Paint.x(720), Paint.y(307), 400 * s);
                Show.loading(done, text);
                track();
                float bar = 570 * s * done;
                if (bar >= 1) Surface.raised(Paint.x(435), Paint.y(474), Math.max(16 * s, bar), 15 * s, Surface.Size.SWITCH, Theme.accent(), 0, false, true);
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
            text = "Almost there";
        }
        // Not when a server was joined first and left much later.
        if (lastDrawn == 0 || System.nanoTime() - lastDrawn < 60_000_000_000L) lastDrawn = System.nanoTime();
    }

    /** Loading later on, such as new resource packs: from the start, and not the launcher's business. */
    public static void again() {
        done = 0;
        base = 0;
    }

    static void track() {
        String percent = Math.round(done * 100) + "%";
        float s = Paint.s, x = Paint.x(430), size = Type.loading(s), y = Math.round(Paint.y(449.5f)) - size * 0.75f, end = x + 580 * s - Type.width(percent, size);
        Type.draw(text, size, x, y, 0xFFFFFFFF, 3 * s, Surface.DROP);
        // Letters are never too small to read, so a tiny window may have no room for both.
        if (end >= x + Type.width(text, size) + size) Type.draw(percent, size, end, y, 0xFFFFFFFF, 3 * s, Surface.DROP);
        Paint.begin();
        Paint.rect(x, Paint.y(471), 580 * s, 28 * s, 0x20FFFFFF);
        Paint.rect(x, Paint.y(469), 580 * s, 28 * s, 0xFF121216);
        Paint.end();
    }

    /** Where the main menu then has its own, in the same letters. */
    static void footer() {
        Paint.at(MainMenu.SIZE, () -> MainMenu.footer("Minecraft " + MainMenu.version(), MainMenu.corner(32), MainMenu.bottom(757), Type.of(Type.ROW), Surface.TEXT));
    }
}
